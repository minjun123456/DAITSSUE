import logging
from zoneinfo import ZoneInfo
import firebase_admin
from firebase_admin import firestore
from firebase_functions import scheduler_fn
from feed import run

@scheduler_fn.on_schedule(schedule='*/5 * * * *', timezone=ZoneInfo('Asia/Seoul'),
                          region='asia-northeast3', timeout_sec=240, memory=256,
                          min_instances=0, max_instances=1, concurrency=1, retry_count=0)
def refresh_community_every_five_minutes(event: scheduler_fn.ScheduledEvent) -> None:
    logging.basicConfig(level=logging.INFO)
    try:
        firebase_admin.get_app()
    except ValueError:
        firebase_admin.initialize_app()
    run(firestore.client())
