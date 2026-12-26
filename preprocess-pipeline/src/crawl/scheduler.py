# src/crawl/scheduler.py
#
# 원티드 수집을 매일 08:00~20:00 (KST) 에 2시간마다 실행하는 상주 스케줄러.
# 목록은 08:00, 20:00 에만 읽고 나머지 시각에는 남은 본문만 읽는다.
# preprocess 컨테이너의 별도 프로세스로 돈다 (main_kafka.py 가 CRAWL_SCHEDULE_ENABLED=true 일 때 띄움).
#
# 정책:
# - 컨테이너 인스턴스는 1개여야 한다. 둘 이상이면 같은 시각에 원티드를 중복 요청한다
#   (후보는 DB UNIQUE 로 중복 저장되지 않는다).
# - 시각은 naive KST. 이 프로세스의 시간대를 Asia/Seoul 로 고정하고, 고정에 실패하면 시작하지 않는다
#   (UTC 로 조용히 돌면 08:00 이 17:00 이 된다).

import logging
import os
import time
from datetime import datetime, timedelta
from typing import Callable

from crawl.main import run

logger = logging.getLogger(__name__)

SCHEDULE_HOURS = (8, 10, 12, 14, 16, 18, 20)
LIST_HOURS = (8, 20)
KST_TZ_NAME = "Asia/Seoul"
KST_UTC_OFFSET = "+0900"


def ensure_kst() -> bool:
    """프로세스 시간대를 KST 로 고정하고, 실제로 +0900 인지 확인한다."""
    os.environ["TZ"] = KST_TZ_NAME
    time.tzset()
    return time.strftime("%z") == KST_UTC_OFFSET


def next_run_after(now: datetime) -> datetime:
    """now 보다 엄격히 늦은 다음 실행 시각(naive KST)."""
    for hour in SCHEDULE_HOURS:
        candidate = now.replace(hour=hour, minute=0, second=0, microsecond=0)
        if candidate > now:
            return candidate

    tomorrow = now + timedelta(days=1)
    return tomorrow.replace(
        hour=SCHEDULE_HOURS[0], minute=0, second=0, microsecond=0
    )


def run_forever(
    stop_event,
    job: Callable[[bool], int] = run,
    now_fn: Callable[[], datetime] = datetime.now,
) -> None:
    """
    stop_event 가 켜질 때까지 정해진 시각마다 job(목록을 읽을지) 을 실행한다.

    - job 이 예외를 던져도 루프는 이어진다 (다음 주기에 다시 시도)
    - 예정 시각보다 일찍 깨면 실행하지 않고 다시 기다린다 (같은 주기 중복 실행 방지)
    """
    while not stop_event.is_set():
        now = now_fn()
        target = next_run_after(now)
        wait_seconds = (target - now).total_seconds()
        logger.info("[CRAWL_SCHEDULE_WAIT]", extra={"next_run": target.isoformat()})

        if stop_event.wait(timeout=wait_seconds):
            break
        if now_fn() < target:
            continue

        _run_job_safely(job, read_lists=target.hour in LIST_HOURS)


def _run_job_safely(job: Callable[[bool], int], read_lists: bool) -> None:
    try:
        exit_code = job(read_lists)
        logger.info(
            "[CRAWL_SCHEDULE_DONE]",
            extra={"exit_code": exit_code, "read_lists": read_lists},
        )
    except Exception:
        logger.exception("[CRAWL_SCHEDULE_JOB_FAILED]")


def run_scheduler_process(stop_event) -> None:
    """자식 프로세스 진입점. 시간대를 KST 로 못 맞추면 시작하지 않는다."""
    if not ensure_kst():
        logger.error(
            "[CRAWL_SCHEDULE_DISABLED] cannot set timezone (tzdata missing?)",
            extra={"timezone": KST_TZ_NAME},
        )
        return

    logger.info("[CRAWL_SCHEDULE_STARTED]", extra={"hours": list(SCHEDULE_HOURS)})
    run_forever(stop_event)
    logger.info("[CRAWL_SCHEDULE_STOPPED]")
