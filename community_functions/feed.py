import logging
import time
from concurrent.futures import ThreadPoolExecutor

import requests
from collector import ACTIVE, LIMIT, collect, new_session, FetchFailure

COLLECTION = 'community_feed'
DOCUMENT = 'current'


def fetch_one(key):
    with new_session() as session:
        return collect(key, session)


def update_board(previous, fetcher=fetch_one, now=None):
    now = int(time.time()) if now is None else int(now)
    previous = previous if isinstance(previous, dict) else {}
    old_sources = previous.get('sources', {})
    if not isinstance(old_sources, dict):
        old_sources = {}
    sources = {}
    due = []
    for key in ACTIVE:
        old = old_sources.get(key, {})
        sources[key] = dict(old) if isinstance(old, dict) else {}
        if int(sources[key].get('retry_at', 0) or 0) <= now:
            due.append(key)
    if not due:
        return None
    with ThreadPoolExecutor(max_workers=len(due)) as pool:
        futures = {key: pool.submit(fetcher, key) for key in due}
        for key, future in futures.items():
            old = sources[key]
            try:
                rows = future.result()
                if not rows:
                    raise FetchFailure('no_posts_or_layout_changed')

                sources[key] = {'posts': rows[:LIMIT], 'status': 'ok', 'last_success_at': now,
                                'last_attempt_at': now, 'retry_at': 0}
                logging.info('%s: %d posts', key, len(rows))
            except Exception as exc:
                reason = str(exc) if isinstance(exc, FetchFailure) else type(exc).__name__
                delay = exc.wait if isinstance(exc, FetchFailure) else 900
                if isinstance(exc, requests.RequestException):
                    reason = 'network_' + type(exc).__name__

                old.pop('cloud_error', None)
                old.update(status=reason[:120], last_attempt_at=now, retry_at=now + max(300, delay))
                logging.warning('%s: %s; retry after %s seconds', key, reason, delay)
    return {'schema_version': 1, 'updated_at': now, 'sources': sources}


def run(db, document=DOCUMENT):
    ref = db.collection(COLLECTION).document(document)
    previous = ref.get().to_dict() or {}
    board = update_board(previous)
    if document == DOCUMENT:
        now = int(time.time())
        cloud = board or previous
        states = cloud.get('sources', {})
        failed = {key for key, state in states.items() if state.get('cloud_error') or state.get('status') != 'ok'}
        if failed:
            local = db.collection(COLLECTION).document('pc').get().to_dict() or {}
            for key in failed:
                state = states[key]
                pc = local.get('sources', {}).get(key, {})
                stamp = pc.get('last_success_at', 0)
                if pc.get('posts') and stamp > state.get('last_success_at', 0) and 0 <= now - stamp <= 900:
                    state.update(posts=pc['posts'], last_success_at=stamp, origin='pc',
                                 cloud_error=state.get('cloud_error') or state['status'], status='ok')
                    board = cloud
                elif state.get('origin') == 'pc' and now - state['last_success_at'] > 900 and state['status'] == 'ok':
                    state['status'] = state.get('cloud_error', 'stale_pc_feed')
                    board = cloud
    if board is not None:
        ref.set(board)
    return board
