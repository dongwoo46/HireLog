# src/recommend/scheduler.py
#
# 매시 40분(KST)에 추천 계산을 실행하는 상주 스케줄러. 그 사이 새 평점이 있으면 10분 안에 점수만 다시 계산
# 회원이 «지금 계산» 을 누르면 10초 안에 모두 계산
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
from typing import Callable, NamedTuple, Optional

import psycopg

from crawl.database import read_dsn
from crawl.run_report import Incident
from crawl.run_repository import close_open_runs
from crawl.scheduler import ensure_kst
from recommend import score_job, vector_job
from recommend.compute_request import claim_requests, finish_requests
from recommend.embedding_model import MODEL_KEY
from recommend.safe_log import log_error
from recommend.taste_repository import has_new_signals

logger = logging.getLogger(__name__)

RUN_MINUTE = 40
# 새 평점이 있는지 보는 간격(분)
_TICK_MINUTES = 10
# «지금 계산» 요청이 있는지 보는 간격
_REQUEST_SECONDS = 10
# 매시 회차가 두 번 밀리지 않는 길이
_MAX_RUN_SECONDS = 50 * 60
_POLL_SECONDS = 1
# 끝내라는 신호를 받고도 안 끝나면 강제 종료
_TERMINATE_SECONDS = 10
# API, 전처리와 같은 서버라 남는 CPU 만 씀
_NICE = 10


class ComputeJob(NamedTuple):
    # 실행 기록의 작업 이름과 못 끝냈을 때 올릴 장애
    name: str
    crashed: str
    # 장애 문구에 쓰는 이름
    label: str
    target: Callable[[], None]


def next_run_after(now: datetime) -> datetime:
    """now 보다 엄격히 늦은 다음 실행 시각(naive KST)."""
    passed = now.minute % _TICK_MINUTES
    tick = now.replace(second=0, microsecond=0) - timedelta(minutes=passed)
    return tick + timedelta(minutes=_TICK_MINUTES)


def run_forever(
    stop_event,
    job: Callable[[datetime], None],
    answer_requests: Callable[[], None],
    now_fn: Callable[[], datetime] = datetime.now,
) -> None:
    """stop_event 가 켜질 때까지 10분마다 job, 그 사이 10초마다 answer_requests 를 실행. 실패해도 다음에 다시 시도."""
    target = next_run_after(now_fn())
    while not stop_event.wait(timeout=_REQUEST_SECONDS):
        is_due = now_fn() >= target
        _keep_running(partial(job, target) if is_due else answer_requests)
        if is_due:
            target = next_run_after(now_fn())


def _keep_running(action: Callable[[], None]) -> None:
    """실패해도 스케줄러가 살아야 하는 자리(시작 확인, 반복)의 공통 경계"""
    try:
        action()
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_JOB_NOT_STARTED]", exc)
    except (OSError, ValueError):
        logger.error("[RECOMMEND_JOB_NOT_STARTED]", exc_info=True)


class Ticker:
    """앞 계산이 길어 40분을 지나쳤으면 다음 확인 때 모두 계산. 건너뛰면 새 공고의 벡터가 안 생김"""

    def __init__(self, stop_event, started: datetime):
        self._stop_event = stop_event
        self._due = _next_full_run(started)

    def __call__(self, at: datetime) -> None:
        if at >= self._due:
            self._due = _next_full_run(at)
            run_jobs(self._stop_event)
        elif _has_new_signals():
            run_in_child(self._stop_event, SCORE_JOB)


def _next_full_run(now: datetime) -> datetime:
    target = now.replace(minute=RUN_MINUTE, second=0, microsecond=0)
    return target if target > now else target + timedelta(hours=1)


def _has_new_signals() -> bool:
    """확인하지 못하면 매시 40분 회차에 맡김."""
    try:
        return has_new_signals(read_dsn(), MODEL_KEY)
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_SIGNAL_CHECK_FAILED]", exc)
        return False


def run_jobs(stop_event) -> bool:
    """
    벡터를 먼저 계산하고 그 벡터로 점수를 매김. 벡터가 실패해도 이미 있는 벡터로 매김

    @return 모두 스스로 끝났는지
    """
    completed = True
    for job in JOBS:
        if stop_event.is_set():
            return False
        completed = run_in_child(stop_event, job) and completed
    return completed


def answer_requests(stop_event) -> None:
    """누른 회원이 있으면 모두 계산. 끄는 중에는 끝냄을 남기지 않아 다시 켤 때 이어서 함."""
    try:
        if not claim_requests(read_dsn()):
            return
        completed = run_jobs(stop_event)
        if not stop_event.is_set():
            finish_requests(read_dsn(), completed)
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_REQUEST_FAILED]", exc)


def run_in_child(stop_event, job: ComputeJob) -> bool:
    """
    계산 프로세스 하나를 띄우고 끝날 때까지 기다림

    강제로 끝난 프로세스는 스스로 결과를 못 남겨, 여기서 실행을 닫고 장애로 올림
    @return 스스로 끝났는지
    """
    process = multiprocessing.get_context("spawn").Process(
        target=job.target, name=job.name
    )
    try:
        process.start()
    except OSError:
        logger.error("[RECOMMEND_JOB_NOT_STARTED]", exc_info=True)
        _report_crash(job, "시작하지 못함")
        return False
    deadline = time.monotonic() + _MAX_RUN_SECONDS
    while process.is_alive() and time.monotonic() < deadline:
        if stop_event.is_set():
            _stop(process)
            _close_run(job, None)
            return False
        process.join(_POLL_SECONDS)

    if process.is_alive():
        _stop(process)
        _report_crash(job, "시간 초과", process.exitcode, timed_out=True)
        return False
    if process.exitcode != 0:
        # -9 는 메모리 부족일 수 있음
        _report_crash(job, f"종료코드 {process.exitcode}", process.exitcode)
        return False
    return True


def _report_crash(
    job: ComputeJob,
    reason: str,
    exit_code: Optional[int] = None,
    timed_out: bool = False,
) -> None:
    detail = {"exit_code": exit_code, "timed_out": timed_out}
    logger.error("[RECOMMEND_CRASHED]", extra={"job": job.name, **detail})
    message = f"{job.label} 계산이 끝나지 못하고 종료됐어요: {reason}"
    _close_run(job, Incident(job.crashed, message, detail))


def report_interrupted() -> None:
    """
    수집기가 계산 도중 꺼져 «실행 중» 으로 남은 기록을 닫고 장애로 올림. 시작할 때 한 번

    그대로 두면 Spring 이 도는 계산으로 보아 밀린 요청을 알리지 못함. 정상 종료는 스스로 닫아 남지 않음
    """
    interrupted = [job for job in JOBS if close_open_runs(read_dsn(), job.name)]
    for job in interrupted:
        _report_crash(job, "계산 도중 수집기가 꺼짐")


def _stop(process) -> None:
    process.terminate()
    process.join(_TERMINATE_SECONDS)
    if process.is_alive():
        process.kill()
        process.join()


def _close_run(job: ComputeJob, incident: Optional[Incident]) -> None:
    try:
        dsn = read_dsn()
        # 벡터 프로세스가 도중에 점수도 매김. 계산은 한 번에 하나라 열린 실행은 모두 방금 끝난 프로세스의 것
        for other in JOBS:
            if other.name != job.name:
                close_open_runs(dsn, other.name)
        close_open_runs(dsn, job.name, incident)
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_CRASH_NOT_RECORDED]", exc)


def compute_vectors() -> None:
    from recommend.score_runner import run_scores
    from recommend.vector_runner import run_vectors

    _compute(lambda dsn: run_vectors(dsn, on_chunk=lambda: run_scores(dsn)))


def compute_scores() -> None:
    from recommend.score_runner import run_scores

    _compute(run_scores)


def _compute(run: Callable[[str], None]) -> None:
    """계산 프로세스가 하는 일. 끝까지 못 가면 0 이 아닌 종료코드."""
    from utils.logger import setup_logging

    setup_logging("INFO")
    ensure_kst()
    os.nice(_NICE)
    try:
        run(read_dsn())
    except psycopg.Error as exc:
        log_error(logger, "[RECOMMEND_DB_FAILED]", exc)
        sys.exit(1)


SCORE_JOB = ComputeJob(
    score_job.JOB_NAME, score_job.CRASHED, "추천 점수", compute_scores
)
JOBS = (
    ComputeJob(vector_job.JOB_NAME, vector_job.CRASHED, "공고 벡터", compute_vectors),
    SCORE_JOB,
)


def run_scheduler_process(stop_event) -> None:
    """자식 프로세스 진입점. 시간대를 KST 로 못 맞추면 시작하지 않음."""
    if not ensure_kst():
        logger.error("[RECOMMEND_SCHEDULE_DISABLED] cannot set timezone")
        return
    logger.info("[RECOMMEND_SCHEDULE_STARTED]", extra={"minute": RUN_MINUTE})
    _keep_running(report_interrupted)
    run_forever(
        stop_event,
        Ticker(stop_event, datetime.now()),
        lambda: answer_requests(stop_event),
    )
    logger.info("[RECOMMEND_SCHEDULE_STOPPED]")
