# src/crawl/scheduler.py
#
# 원티드 수집을 매시간(KST) 실행하는 상주 스케줄러.
# 목록은 4시간마다 읽고 나머지 시각에는 남은 본문, 회사, 다시 확인할 공고만 읽는다.
# 원티드가 끝나면 이어서 정부 출처의 회사 정보를 읽는다. 원티드를 건너뛰거나 실패해도 읽는다.
# 집 중계기가 모두 꺼져 있거나 읽을 것이 없는 시각은 실행 기록 없이 건너뛴다.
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

import psycopg

from crawl.candidate_repository import fetch_detail_targets
from crawl.company_repository import fetch_company_targets
from crawl.database import read_dsn
from crawl.gov_repository import seed_chosen_companies
from crawl.gov_runner import GovSource, run_gov_source
from crawl.gov_sources import GOV_SOURCES
from crawl.main import EXIT_OK, run
from crawl.recheck_repository import fetch_recheck_targets
from crawl.relay_client import RelayUnavailableError, pick_relay

logger = logging.getLogger(__name__)

SCHEDULE_HOURS = tuple(range(24))
LIST_HOURS = (0, 4, 8, 12, 16, 20)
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
    return tomorrow.replace(hour=SCHEDULE_HOURS[0], minute=0, second=0, microsecond=0)


def run_scheduled(read_lists: bool) -> int:
    """
    정기 수집 한 번. 건너뛴 회차는 기록하지 않는다.

    오래 건너뛰면 Spring 의 «14시간 넘게 수집 없음» 이 알림
    """
    try:
        pick_relay()
    except RelayUnavailableError:
        logger.warning("[CRAWL_SKIPPED_NO_RELAY]", exc_info=True)
        return EXIT_OK
    if not read_lists and not _has_pages_to_read(read_dsn()):
        logger.info("[CRAWL_SKIPPED_NOTHING_TO_READ]")
        return EXIT_OK
    return run(read_lists)


def run_hourly(read_lists: bool) -> int:
    """원티드 회차와 정부 출처 회차. 한쪽이 실패해도 다른 쪽은 돈다."""
    try:
        return run_scheduled(read_lists)
    finally:
        _seed_chosen_safely()
        for source in GOV_SOURCES:
            _run_gov_safely(source)


def _seed_chosen_safely() -> None:
    """고른 사업장이 있어야 국민연금과 벤처가 읽음. 실패해도 정부 회차는 돔"""
    try:
        dsn = read_dsn()
        if dsn:
            seed_chosen_companies(dsn)
    except (psycopg.Error, ValueError) as exc:
        _log_error_type("[GOV_SEED_FAILED]", exc)


def _run_gov_safely(source: GovSource) -> None:
    try:
        run_gov_source(source)
    except (psycopg.Error, ValueError) as exc:
        _log_error_type("[GOV_JOB_FAILED]", exc, source=source.code)


def _log_error_type(event: str, error: Exception, **fields: str) -> None:
    """DB 예외 메시지에 DSN 비밀번호가 실릴 수 있어 종류만 기록한다."""
    logger.error(event, extra={"error_type": type(error).__name__, **fields})


def _has_pages_to_read(dsn: str) -> bool:
    return bool(
        fetch_detail_targets(dsn, 1)
        or fetch_company_targets(dsn, 1)
        or fetch_recheck_targets(dsn, 1)
    )


def run_forever(
    stop_event,
    job: Callable[[bool], int] = run_hourly,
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
    except Exception as exc:
        _log_error_type("[CRAWL_SCHEDULE_JOB_FAILED]", exc)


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
