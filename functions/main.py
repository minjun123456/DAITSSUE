import logging
import os
from zoneinfo import ZoneInfo

import firebase_admin
from firebase_admin import firestore
from firebase_functions import scheduler_fn
from firebase_functions.params import SecretParam

from news_live import run

NAVER_CLIENT_ID = SecretParam("NAVER_CLIENT_ID")
NAVER_CLIENT_SECRET = SecretParam("NAVER_CLIENT_SECRET")


@scheduler_fn.on_schedule(
    schedule="* * * * *",
    timezone=ZoneInfo("Asia/Seoul"),
    region="asia-northeast3",
    timeout_sec=55,
    memory=512,
    min_instances=0,
    max_instances=1,
    concurrency=1,
    retry_count=0,
    secrets=[NAVER_CLIENT_ID, NAVER_CLIENT_SECRET],
)
def refresh_news_every_minute(event: scheduler_fn.ScheduledEvent) -> None:
    logging.basicConfig(level=logging.INFO)
    if not firebase_admin._apps:


        firebase_admin.initialize_app()
    run(
        db=firestore.client(),
        client_id=NAVER_CLIENT_ID.value,
        client_secret=NAVER_CLIENT_SECRET.value,
        provider=os.environ.get("NAVER_API_PROVIDER", "developers").strip().lower(),
    )


from firebase_admin import messaging
from google.api_core.exceptions import AlreadyExists
from firebase_functions import firestore_fn
from datetime import datetime, timedelta, timezone
from notification_logic import change_events


def _db():
    if not firebase_admin._apps:
        firebase_admin.initialize_app()
    return firestore.client()


def _send(db, uid, settings, *, event_id, issue_id, title, body, comment_id="", image_url=""):
    token = settings.get('token')
    if not settings.get('notify') or not isinstance(token,str) or not token:
        return False
    payload = {"uid": uid, "eventId": event_id, "issueId": issue_id, "title": title[:150], "body": body[:700]}
    if comment_id:
        payload["commentId"] = comment_id
    if image_url:
        payload["imageUrl"] = image_url
    try:
        messaging.send(messaging.Message(token=token, data=payload,
            android=messaging.AndroidConfig(priority='high', ttl=timedelta(minutes=10))))
        return True
    except messaging.UnregisteredError:

        ref=db.collection('news_user_settings').document(uid)
        @firestore.transactional
        def clear(tx):
            if (ref.get(transaction=tx).to_dict() or {}).get('token')==token:
                tx.update(ref,{'token':''})
        clear(db.transaction())
        return False
    except Exception:
        logging.exception('Push delivery failed')
        return False


def _alert_photo(db, issue_id, title):
    try:
        data = db.collection("issues").document(issue_id).get().to_dict() or {}
        for article in data.get("articles", []):
            url = article.get("image_url")
            if (article.get("title") == title and article.get("verified_url")
                    and article.get("image_status") == "accessible"
                    and isinstance(url, str) and url.startswith("https://") and len(url) <= 700):
                return url
    except Exception:
        logging.warning("Alert photo metadata unavailable for issue %s", issue_id, exc_info=True)
    return ""


@scheduler_fn.on_schedule(schedule='* * * * *',timezone=ZoneInfo('Asia/Seoul'),region='asia-northeast3',
                          timeout_sec=120,memory=256,max_instances=1,concurrency=1,retry_count=0)
def send_news_notifications(event: scheduler_fn.ScheduledEvent) -> None:
    db=_db()
    current=db.collection('news_rankings').document('current').get().to_dict() or {}
    stamp=current.get('updated_at')
    if not stamp or datetime.now(timezone.utc)-stamp>timedelta(minutes=5):return
    cutoff=stamp-timedelta(minutes=10)
    old=list(db.collection('news_rank_history').where('updated_at','<=',cutoff).order_by('updated_at',direction="DESCENDING").limit(1).stream())
    if not old:return
    previous=old[0].to_dict()
    if cutoff-previous['updated_at']>timedelta(minutes=3):return
    photos = {}

    for user in db.collection('news_user_settings').where('notify','==',True).stream():
        settings=user.to_dict() or {}
        if not settings.get('token'):continue
        ref=db.collection('_news_notification_state').document(user.id)
        state=ref.get().to_dict() or {}
        if state.get('board')==stamp:continue
        last=state.get('sent_at')
        if last and stamp-last<timedelta(minutes=10):continue
        events=change_events(current.get('issues',[]),previous.get('issues',[]),settings)
        if not events:continue
        recent=state.get('events',{})

        filtered=[(i,k,t) for i,k,t in events if i not in recent or stamp-recent[i]>timedelta(hours=1)]
        if not filtered:continue
        issue,kind,title=filtered[0]
        if issue not in photos:
            photos[issue] = _alert_photo(db, issue, title)
        event_id = f"rank:{int(stamp.timestamp())}:{issue}"
        if _send(db, user.id, settings, event_id=event_id, issue_id=issue,
                 title="다이슈 · " + kind, body=title, image_url=photos[issue]):
            recent={i:ts for i,ts in recent.items() if stamp-ts<timedelta(hours=1)}
            recent[issue]=stamp
            ref.set({'board':stamp,'sent_at':stamp,'events':recent})


@firestore_fn.on_document_created(document='issue_comments/{commentId}',region='asia-northeast3')
def notify_comment_reply(event) -> None:
    if event.data is None:return
    reply=event.data.to_dict() or {}
    parent_id = reply.get("parentId")
    issue_id = reply.get("issueId")
    if not parent_id or not issue_id:
        return
    db=_db()
    parent=db.collection('issue_comments').document(parent_id).get().to_dict() or {}
    uid=parent.get('uid')
    if not uid or uid==reply.get('uid') or parent.get('deleted') or parent.get('issueId')!=reply.get('issueId'):return
    settings=db.collection('news_user_settings').document(uid).get().to_dict() or {}
    if not settings.get("notify") or not settings.get("token"):
        return

    comment_id = event.params["commentId"]
    ref = db.collection("_news_reply_events").document(comment_id)
    try:
        ref.create({"created_at": datetime.now(timezone.utc)})
    except AlreadyExists:
        return
    _send(db, uid, settings, event_id=f"reply:{comment_id}", issue_id=issue_id, comment_id=comment_id,
          title="다이슈 · 새 답글", body="작성한 댓글에 답글이 등록됐어요.")
