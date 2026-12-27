# src/recommend/scheduler.py
#
# 매시 40분(KST)에 추천 계산을 실행하는 상주 스케줄러
#
# 정책:
# - 계산은 따로 띄운 프로세스가 하고 끝나면 종료. 모델이 메모리를 계속 차지하지 않음
# - 수집은 정각에 시작. 수집이 길어져도 막히지 않게 수집 스케줄러와 나눔
# - 컨테이너 인스턴스는 1개여야 함

import logging
import multiprocessing
import os
import sys
import time
from datetime import datetime, timedelta
from functools import partial
from typing import Callable, Optional

import psycopg

from crawl.database import read_dsn
from crawl.run_report import Incident
from crawl.run_repository import close_open_runs
from crawl.scheduler import ensure_kst
from recommend.safe_log import log_error
from recommend.vector_job import CRASHED, JOB_NAME

logger = logging.getLogger(__name__)

RUN_MINUTE = 40
# 다음 회차와 겹치지 않는 길이
_MAX_RUN_SECONDS = 50 * 60
_POLL_SECONDS = 1
# 끝내라는 신호를 받고도 안 끝나면 강제 종료
_TERMINATE_SECONDS = 10
# API, 전처리와 같은 서버라 남는 CPU 만 씀
_NICE = 10


def next_run_after(now: datetime) -> datetime:
    """now 보다 엄격히 늦은 다음 실행 시각(naive KST)."""
    target = now.replace(minute=RUN_MINUTE, second=0, microsecond=0)
    return target if target > now else target + timedelta(hours=1)


def run_forever(
    stop_event,
    job: Callable[[], None],
    now_fn: Callable[[], datetime] = datetime.now,
) -> None:
    """stop_event 가 켜질 때까지 매시 job 을 실행. 실패해도 다음 시각에 다시 시도."""
    while not stop_event.is_set():
        now = now_fn()
        target = next_run_after(now)
        if stop_event.wait(timeout=(target - now).total_seconds()):
            break
        # 예정보다 일찍 깨면 같은 시각을 두 번 돌지 않게 다시 기다림
        if now_fn() < target:
            continue
        try:
            job()
        except (OSError, ValueError):
            logger.error("[RECOMMEND_JOB_NOT_STARTED]", exc_info=True)


def run_in_child(stop_event, target: Callable[[], None]) -> None:
    """
    계산 프로세스 하나를 띄우고 끝날 때까지 기다림

    강제로 끝난 프로세스는 스스로 결과를 못 남겨, 여기서 실행을 닫고 장애로 올림
    """
    process = multiprocessing.get_context("spawn").Process(
        target=target, name="recommend-compute"
    )
    try:
        process.start()
    except OSError:
        logger.error("[RECOMMEND_JOB_NOT_STARTED]", exc_info=True)
        _report_crash("시작하지 못함")
        return
    deadline = time.monotonic() + _MAX_RUN_SECONDS
    while process.is_alive() and time.monotonic() < deadline:
        if stop_event.is_set():
            _stop(process)
            _close_run(None)
            return
        process.join(_POLL_SECONDS)

    if process.is_alive():
        _stop(process)
        _report_crash("시간 초과", process.exitcode, timed_out=True)
    elif process.exitcode != 0:
        # -9 는 메모리 부족일 수 있음
        _report_crash(f"종료코드 {process.exitcode}", process.exitcode)


def _report_crash(
    reason: str, exit_code: Optional[int] = None, timed_out: bool = False
) -> None:
    detail = {"exit_code": exit_code, "timed_out": timed_out}
    logger.error("[RECOMMEND_CRASHED]", extra=detail)
    message = f"공고 벡터 계산이 끝나지 못하고 종료됐어요: {reason}"
    _close_run(Incident(CRASHED, message, detail))


def _stop(process) -> None:
    process.terminate()
    process.join(_TERMINATE_SECONDS)
    if process.is_alive():
        process.kill()
        process.join()


def _close_run(incident: Optional[Incident]) -> None:
    try:
        close_open_runs(read_dsn(), JOB_NAME, incident)
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_CRASH_NOT_RECORDED]", exc)


def compute() -> None:
    """계산 프로세스의 진입점. 끝까지 못 가면 0 이 아닌 종료코드."""
    from recommend.vector_runner import run_vectors
    from utils.logger import setup_logging

    setup_logging("INFO")
    ensure_kst()
    os.nice(_NICE)
    try:
        run_vectors(read_dsn())
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_DB_FAILED]", exc)
        sys.exit(1)


def run_scheduler_process(stop_event) -> None:
    """자식 프로세스 진입점. 시간대를 KST 로 못 맞추면 시작하지 않음."""
    if not ensure_kst():
        logger.error("[RECOMMEND_SCHEDULE_DISABLED] cannot set timezone")
        return
    logger.info("[RECOMMEND_SCHEDULE_STARTED]", extra={"minute": RUN_MINUTE})
    run_forever(stop_event, partial(run_in_child, stop_event, compute))
    logger.info("[RECOMMEND_SCHEDULE_STOPPED]")
