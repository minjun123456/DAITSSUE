from __future__ import annotations

import gzip
from collections import Counter
import hashlib
import json
import logging
import os
import time
import uuid
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timedelta, timezone
from email.utils import parsedate_to_datetime
from typing import Any
from urllib.parse import quote, urlparse

import feedparser
import requests
from firebase_admin import firestore
from ranking_engine import (CATALOG, CATEGORY_LIST, build_issues, clean, public_issue, utc, normalize_url, titles_match, issue_urls)

LOG = logging.getLogger(__name__)
LOG.setLevel(logging.INFO)
QUERY_MAP = {c['name']:c['queries'] for c in CATALOG['categories']}
SEARCH_ITEMS = 14
REQUEST_TIMEOUT = (3,7)
HEADERS = {'User-Agent':'DaitssueEducationalNewsReader/1.1'}
MAX_CACHED_BYTES = 600_000
CACHE_FRESH_SECONDS = 20 * 60
MAX_ISSUE_WRITES_PER_MINUTE = 8
MAX_BOOTSTRAP_WRITES = 300
STATE_COLLECTION = '_daitssue_collector'
STATE_ID = 'minute_news_cache'
HISTORY_ID = 'news_issue_history_v5'
LOCK_ID = 'minute_news_lock'
BOARD_COLLECTION = 'news_rankings'
BOARD_ID = 'current'
SCHEMA_VERSION = 5


def iso_time(value: Any) -> str:
    if isinstance(value,datetime): dt=value
    else:
        try: dt=parsedate_to_datetime(str(value))
        except (TypeError,ValueError,OverflowError): return ''
    if dt.tzinfo is None:dt=dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc).isoformat(timespec='seconds')


def parse_iso(value: Any) -> datetime:
    return utc(value) or datetime(1970,1,1,tzinfo=timezone.utc)


def publisher_from_url(url: str) -> str:
    return (urlparse(url).hostname or 'unknown').lower().removeprefix('www.')


def fetch_naver(query:str, category:str, client_id:str, secret:str, provider:str) -> list[dict]:
    if provider=='ncloud':
        url='https://naverapihub.apigw.ntruss.com/search/v1/news'
        headers={'X-NCP-APIGW-API-KEY-ID':client_id,'X-NCP-APIGW-API-KEY':secret}
    else:
        url='https://openapi.naver.com/v1/search/news.json'
        headers={'X-Naver-Client-Id':client_id,'X-Naver-Client-Secret':secret}
    response=requests.get(url,headers=headers,params={'query':query,'display':SEARCH_ITEMS,'sort':'date'},timeout=REQUEST_TIMEOUT)
    response.raise_for_status()
    output=[]
    items = response.json().get('items')
    if not isinstance(items, list):
        raise ValueError('Invalid Naver search response')
    for item in items:
        if not isinstance(item, dict):
            continue
        original_url=item.get('originallink') or item.get('link') or ''
        title=clean(item.get('title'))
        published_at=iso_time(item.get('pubDate'))
        if not title or not original_url or not published_at:continue
        public_link=item.get('link') or ''
        output.append({'title':title,'description':clean(item.get('description')),
                       'url':original_url,'link':public_link if public_link != original_url else '',
                       'publisher':publisher_from_url(original_url),
                       'published_at':published_at,'category':category,'source':'naver'})
    return output


def fetch_google(query:str,category:str) -> list[dict]:
    url=f'https://news.google.com/rss/search?q={quote(query)}&hl=ko&gl=KR&ceid=KR:ko'
    response=requests.get(url,headers=HEADERS,timeout=REQUEST_TIMEOUT)
    response.raise_for_status()
    parsed=feedparser.parse(response.content)
    if not parsed.entries and (parsed.bozo or not parsed.version):raise ValueError('Google 뉴스 RSS 파싱 실패')
    output=[]
    for entry in parsed.entries[:SEARCH_ITEMS]:
        src=entry.get('source') or {}
        publisher=clean(src.get('title')) or publisher_from_url(entry.get('link',''))
        title=clean(entry.get('title'))
        suffix=' - '+publisher
        if publisher and title.casefold().endswith(suffix.casefold()):title=title[:-len(suffix)].strip()
        news_url=entry.get('link','')
        published=iso_time(entry.get('published'))
        if title and news_url and published:
            output.append({'title':title,'description':'','url':news_url,'publisher':publisher,
                           'published_at':published,'category':category,'source':'google'})
    return output


def _selected_bucket_keys(now:datetime) -> list[tuple[str,int,str,str]]:

    idx=int(now.timestamp()//60)%4
    return [(category,idx,source,queries[idx]) for category,queries in QUERY_MAP.items()
            for source in ('naver','google')]


def update_search_cache(previous_buckets:dict,now:datetime,client_id:str,secret:str,provider:str):
    buckets={k:v for k,v in previous_buckets.items() if k.startswith('v5_')}
    jobs=_selected_bucket_keys(now)
    successes=0
    def fetch(job):
        category,query_index,source,query=job
        key=f'v5_{CATEGORY_LIST.index(category)}_{query_index}_{source}'
        items=(fetch_naver(query,category,client_id,secret,provider)
               if source=='naver' else fetch_google(query,category))

        return key,items
    with ThreadPoolExecutor(max_workers=10) as executor:
        futures={executor.submit(fetch,job):job for job in jobs}
        for future in as_completed(futures):
            try:
                key,items=future.result()
                buckets[key]={'checked_at':now.isoformat(),'articles':items}
                successes+=1
            except Exception as exc:
                category,index,source,_=futures[future]
                LOG.warning('수집 실패 %s %d %s: %s',category,index,source,str(exc)[:160])
    for key in list(buckets):
        if (now-parse_iso(buckets[key].get('checked_at'))).total_seconds()>CACHE_FRESH_SECONDS:
            buckets.pop(key,None)

    while len(json.dumps(buckets,ensure_ascii=False).encode('utf-8'))>MAX_CACHED_BYTES:
        longest=max(buckets,key=lambda k:len(buckets[k].get('articles',[])))
        if len(buckets[longest]['articles'])<=5:raise RuntimeError('검색 캐시가 너무 큽니다')
        buckets[longest]['articles'].pop()
    return buckets,successes


def _category_is_ready(buckets:dict,category:str,now:datetime) -> bool:
    category_id=CATEGORY_LIST.index(category)
    for idx in range(4):
        for source in ('naver','google'):
            bucket=buckets.get(f'v5_{category_id}_{idx}_{source}')
            if not bucket:return False
            if (now-parse_iso(bucket.get('checked_at'))).total_seconds()>CACHE_FRESH_SECONDS:return False
    return True


def compute_desired_issues(buckets:dict,now:datetime,history:dict):
    ready=[c for c in CATEGORY_LIST if _category_is_ready(buckets,c,now)]

    articles=[]
    for key,bucket in buckets.items():
        if not key.startswith('v5_'): continue
        if (now-parse_iso(bucket.get('checked_at'))).total_seconds()>CACHE_FRESH_SECONDS: continue
        articles.extend(bucket.get('articles',[]))
    issues,new_history=build_issues(articles,now,history)
    return (issues,new_history,ready) if issues else (None,None,ready)




def reuse_existing_issue_ids(db,state:dict,issues:list[dict],history:dict) -> None:




    if state.get('schema_version')==SCHEMA_VERSION:return
    old_ids=state.get('active_ids',[])
    previous=[]
    for old_id in old_ids[:120]:
        snap=db.collection('issues').document(old_id).get()
        data=snap.to_dict() or {}
        if data.get('collector_version')==SCHEMA_VERSION:continue
        urls={normalize_url(a.get('url','')) for a in data.get('articles',[])
              if isinstance(a,dict) and a.get('url')}
        previous.append((old_id,urls,data.get('title','')))
    assigned=set()
    for issue in issues:
        new_urls={normalize_url(a['url']) for a in issue.get('articles',[])}
        best=None
        for old_id,old_urls,old_title in previous:
            if old_id in assigned:continue
            common=len(new_urls & old_urls)

            if common>=1:
                value=(2,common)
            elif titles_match(issue['title'],old_title):
                value=(1,1)
            else:continue
            if best is None or value>best[0]:best=(value,old_id)
        if best:
            old_id=best[1]
            assigned.add(old_id)
            new_id=issue['id']
            issue['id']=old_id
            if new_id in history:history[old_id]=history.pop(new_id)


def reconnect_archived_issues(db, state, issues, history):

    active = set(state.get('active_ids', []))
    reserved = {issue['id'] for issue in issues}
    pending = [issue for issue in issues if issue['id'] not in active]
    keys_by_id = {issue['id']: article_keys(issue) for issue in pending}
    keys = sorted(set().union(*keys_by_id.values()))
    owners = {}
    for start in range(0, len(keys), 30):
        requested = set(keys[start:start + 30])
        for snap in db.collection('issues').where(
            filter=firestore.FieldFilter('article_identity_keys', 'array_contains_any', list(requested))
        ).stream():
            for key in requested.intersection((snap.to_dict() or {}).get('article_identity_keys', [])):
                owners.setdefault(key, set()).add(snap.id)
    for issue in pending:
        old_id = issue['id']
        matches = set().union(*(owners.get(key, set()) for key in keys_by_id[old_id]))
        if len(matches) != 1:
            continue
        retained_id = matches.pop()
        if retained_id in reserved:
            continue
        reserved.add(retained_id)
        issue['id'] = retained_id
        if old_id in history:
            history[retained_id] = history.pop(old_id)


def article_keys(issue):
    return {hashlib.sha256(url.encode()).hexdigest() for url in issue_urls(issue.get('articles', []))}


def _issue_hash(issue:dict) -> str:

    payload={key:value for key,value in issue.items() if key not in ('id','score','score_parts','rank')}
    payload['identity_index_version'] = 1
    def serialize(obj):
        if isinstance(obj,datetime):return obj.isoformat()
        raise TypeError(type(obj).__name__)
    return hashlib.sha256(json.dumps(payload,default=serialize,sort_keys=True,ensure_ascii=False).encode()).hexdigest()[:20]


def acquire_lock(db,now:datetime,owner:str) -> bool:
    ref=db.collection(STATE_COLLECTION).document(LOCK_ID)
    @firestore.transactional
    def transaction_lock(tx):
        snap=ref.get(transaction=tx)
        data=snap.to_dict() or {}
        if data.get('until') and parse_iso(data['until'])>now:return False
        tx.set(ref,{'owner':owner,'until':(now+timedelta(seconds=75)).isoformat()})
        return True
    return transaction_lock(db.transaction())


def release_lock(db,owner:str) -> None:
    ref=db.collection(STATE_COLLECTION).document(LOCK_ID)
    @firestore.transactional
    def transaction_release(tx):
        snap=ref.get(transaction=tx)
        if (snap.to_dict() or {}).get('owner')==owner:
            tx.set(ref,{'until':datetime.now(timezone.utc).isoformat()},merge=True)
    transaction_release(db.transaction())


def pack_state(state):
    packed = dict(state)
    bulky = {k: packed.pop(k) for k in ("buckets", "active_ids", "hashes") if k in packed}
    packed["cache_gzip"] = gzip.compress(json.dumps(bulky, ensure_ascii=False).encode(), compresslevel=3)
    return packed


def unpack_state(state):
    blob = state.pop("cache_gzip", None)
    if blob:
        state.update(json.loads(gzip.decompress(blob)))
    return state


def save_updates(db,state:dict,issues:list[dict],now:datetime, complete:bool=True) -> tuple[dict,int]:

    coll=db.collection('issues')
    previous_active=set(state.get('active_ids',[]))
    hashes=dict(state.get('hashes',{}))
    issue_ids = {issue['id'] for issue in issues}
    signatures = {issue['id']: _issue_hash(issue) for issue in issues}
    old_issues=[issue for issue in issues if issue['id'] in previous_active]
    new_issues=[issue for issue in issues if issue['id'] not in previous_active]
    board_ref = db.collection(BOARD_COLLECTION).document(BOARD_ID)
    old_board = (board_ref.get().to_dict() or {}) if old_issues else {}
    saved_rows = {}
    if old_board.get('verified_rows') and old_board.get('quality_version') == 1:
        saved_rows = {row['id']: row for row in old_board.get('issues', [])}
    changed_categories = {
        issue['id'] for issue in old_issues
        if issue['id'] in saved_rows and saved_rows[issue['id']].get('category') != issue['category']
    }
    budget=MAX_BOOTSTRAP_WRITES if state.get('schema_version')!=SCHEMA_VERSION else MAX_ISSUE_WRITES_PER_MINUTE
    batch=db.batch()
    writes=0

    for issue in sorted(new_issues + old_issues, key=lambda issue: issue['id'] not in changed_categories):
        if writes>=budget:break
        signature = signatures[issue['id']]
        if issue['id'] in previous_active and hashes.get(issue['id'])==signature:continue
        data={k:v for k,v in issue.items() if k!='id'}
        data.update({'live_active':True,'collector_version':SCHEMA_VERSION,'updated_at':now})
        lead = data['articles'][0]
        if lead.get('body_key'):
            verified = db.collection('_news_verified_bodies').document(lead['body_key']).get().to_dict() or {}
            body = verified.get('text') if verified.get('url') == lead.get('verified_url') else None
            if not body and lead.get('verified_url'):
                stored = coll.document(issue['id']).get().to_dict() or {}
                body = next(
                    (article['verified_body'] for article in stored.get('articles', [])
                     if isinstance(article, dict) and article.get('verified_body')
                     and article.get('verified_url') == lead['verified_url']),
                    None,
                )
            if body:
                data['articles'] = [{**lead, 'verified_body': body}, *data['articles'][1:]]
        keys = sorted(article_keys(issue))
        if keys:
            data['article_identity_keys'] = firestore.ArrayUnion(keys)
        batch.set(coll.document(issue['id']),data,merge=True)
        hashes[issue['id']]=signature
        previous_active.add(issue['id'])
        writes+=1
    for old_id in sorted(previous_active - issue_ids) if complete else []:
        if writes>=budget:break
        batch.set(coll.document(old_id),{'live_active':False},merge=True)
        previous_active.remove(old_id)
        hashes.pop(old_id,None)
        writes+=1

    state.update({'active_ids':sorted(previous_active),
                  'hashes':{key:value for key,value in hashes.items() if key in previous_active},
                  'schema_version':SCHEMA_VERSION,'last_success_at':now,'last_updated_count':writes})

    deferred = [i['id'] for i in issues if i['id'] in previous_active and hashes.get(i['id']) != signatures[i['id']]]
    if deferred and not (old_board.get('verified_rows') and old_board.get('quality_version') == 1):
        for snap in db.get_all([coll.document(key) for key in deferred]):
            if snap.exists and any(a.get('verified_url') for a in (snap.to_dict() or {}).get('articles', [])):
                saved_rows[snap.id] = public_issue({**snap.to_dict(), 'id': snap.id})
    board_issues = []
    for issue in issues:
        key = issue['id']
        if key not in previous_active:
            continue
        if hashes.get(key) == signatures[key]:
            board_issues.append(public_issue(issue))
        elif key in saved_rows:
            row = dict(saved_rows[key])
            row.update({k: issue[k] for k in ('rank', 'score', 'score_parts')})
            board_issues.append(row)
    board_doc={'updated_at':now,'collector_version':SCHEMA_VERSION,'verified_rows':True,'quality_version':1,'issue_count':len(board_issues),
               'issues':board_issues,'ranking_weights':{'coverage':30,'publishers':25,'freshness':25,'velocity':20}}
    while len(json.dumps(board_doc,ensure_ascii=False,default=lambda x:x.isoformat()).encode())>700_000 and board_issues:
        board_issues.pop()
        board_doc['issue_count']=len(board_issues)
    batch.set(board_ref, board_doc)


    minute = int(now.timestamp() // 60)
    if minute % 2 == 0:
        snapshot = {
            'updated_at': now,
            'issues': [{key: value for key, value in issue.items() if key not in ('description', 'score_parts')}
                       for issue in board_issues],
        }
        batch.set(db.collection('news_rank_history').document(str(minute % 60)), snapshot)
    batch.set(db.collection(STATE_COLLECTION).document(STATE_ID), pack_state(state))
    batch.commit()
    LOG.info('news_published %s', json.dumps({'issues':len(board_issues), 'detail_writes':writes, 'categories':Counter(row['category'] for row in board_issues)}, ensure_ascii=False))
    return state,writes


def run(db,client_id:str,client_secret:str,provider:str='developers') -> None:
    if not client_id or not client_secret:raise ValueError('Naver API 인증 정보 없음')
    if provider not in ('developers','ncloud'):raise ValueError('NAVER_API_PROVIDER 잘못된 값')
    started = time.monotonic()
    now=datetime.now(timezone.utc)
    owner=str(uuid.uuid4())
    if not acquire_lock(db,now,owner):
        LOG.info('이전 수집 실행 중, 예약 실행 생략')
        return
    try:
        ref=db.collection(STATE_COLLECTION).document(STATE_ID)
        state=unpack_state(ref.get().to_dict() or {})
        buckets,successes=update_search_cache(state.get('buckets',{}),now,client_id,client_secret,provider)
        if successes == 0:
            LOG.warning('news_search_unavailable: continuing queued article checks')
        state['buckets']=buckets
        history_ref=db.collection(STATE_COLLECTION).document(HISTORY_ID)
        history=(history_ref.get().to_dict() or {}).get('issues',{})
        from article_quality import qualify_batch
        rows = [row for bucket in buckets.values() for row in bucket.get("articles", [])]
        approved = qualify_batch(db, rows, now, CATEGORY_LIST)
        ready = [c for c in CATEGORY_LIST if _category_is_ready(buckets, c, now)]
        issues, new_history = build_issues(approved, now, history)
        if not issues:
            state.update({'schema_version':state.get('schema_version',4),'last_collection_at':now})
            ref.set(pack_state(state))
            LOG.warning('최근 24시간 유효 기사 없음. 검색 준비 %d/%d, 이전 보드 유지',len(ready),len(CATEGORY_LIST))
            return
        reuse_existing_issue_ids(db,state,issues,new_history)
        reconnect_archived_issues(db,state,issues,new_history)
        state,_=save_updates(db,state,issues,now,complete=successes > 0 and len(ready)==len(CATEGORY_LIST))

        reduced={}
        for key,value in sorted(new_history.items(),key=lambda kv:kv[1].get('seen_at',''),reverse=True)[:300]:
            reduced[key]={**value,'urls':value.get('urls',[])[:12]}
        history_ref.set({'issues':reduced,'updated_at':now})
        LOG.info('1분 수집 성공: API %d/%d, 보드후보 %d',successes,len(_selected_bucket_keys(now)),len(issues))
    finally:
        release_lock(db,owner)
        LOG.info("news_run_seconds %.2f", time.monotonic() - started)
