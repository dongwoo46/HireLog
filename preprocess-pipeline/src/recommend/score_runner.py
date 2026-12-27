# src/recommend/score_runner.py
#
# 저장된 벡터와 회사 값으로 공고의 추천 점수를 매기는 한 회차. 문장 모델은 올리지 않음

import logging
import time
from dataclasses import dataclass, field
from datetime import datetime
from typing import Any, Dict, List, Mapping, Optional

import psycopg

from crawl.run_report import Incident, Judgement, RunStatus
from crawl.run_repository import finish_run, resolve_incidents, start_run
from recommend.embedding_model import MODEL_KEY
from recommend.memory import peak_memory_mb
from recommend.readiness import read_readiness
from recommend.safe_log import log_error
from recommend.salary_model import SalaryModel, train_salary
from recommend.score_job import (
    ALL_INCIDENTS,
    CRASHED,
    FAILED,
    INTERRUPTED,
    JOB_NAME,
)
from recommend.score_repository import (
    PostingVectors,
    Prediction,
    fetch_companies,
    fetch_member,
    fetch_members,
    fetch_postings,
    fetch_salary_model,
    fetch_vectors,
    is_salary_trained_since,
    save_predictions,
    save_salary_model,
)
from recommend.start_score import score_postings

logger = logging.getLogger(__name__)

# 연봉 모델은 하루 한 번. 이 시각이 지난 첫 회차가 학습
_TRAIN_HOUR = 5
_ERRORS = (psycopg.Error, ArithmeticError, LookupError, RuntimeError, ValueError)


@dataclass
class ScoreResult:
    members: int = 0
    postings: int = 0
    # 새 행을 남긴 공고 수
    changed: int = 0
    seconds: int = 0
    peak_memory_mb: int = 0
    # 이번 회차에 학습했을 때만. 회사 수와 오차
    salary: Optional[Dict[str, Any]] = None
    # 예외 메시지에는 DSN 이나 저장하려던 값이 실릴 수 있어 종류만 저장
    error_type: Optional[str] = None
    interrupted: bool = False
    # 실패한 회원 번호와 예외 종류
    failed: Dict[int, str] = field(default_factory=dict)

    @property
    def is_failed(self) -> bool:
        return self.error_type is not None or bool(self.failed)

    def metrics(self) -> Dict[str, Any]:
        return dict(self.__dict__)


def run_scores(dsn: str) -> None:
    """커리어 파일을 올린 회원마다 점수를 매김. 회원이 없으면 기록 없이 끝냄."""
    members = fetch_members(dsn, MODEL_KEY)
    if not members:
        resolve_incidents(dsn, JOB_NAME, ALL_INCIDENTS)
        logger.info("[RECOMMEND_SCORE_NOTHING_TO_DO]")
        return

    run = start_run(dsn, JOB_NAME)
    result = ScoreResult(members=len(members), interrupted=run.interrupted)
    started = time.monotonic()
    try:
        _score_members(dsn, members, result)
    except _ERRORS as exc:
        result.error_type = type(exc).__name__
        log_error(logger, "[RECOMMEND_SCORE_FAILED]", exc)
    result.seconds = round(time.monotonic() - started)
    result.peak_memory_mb = peak_memory_mb()

    status = RunStatus.FAILED if result.is_failed else RunStatus.SUCCEEDED
    finish_run(dsn, run.run_id, status, result.metrics(), judge_scores(result))
    logger.info("[RECOMMEND_SCORE_DONE]", extra=result.metrics())


def _score_members(dsn: str, members: List[int], result: ScoreResult) -> None:
    now = datetime.now()
    _train_salary_daily(dsn, now, result)
    salary = fetch_salary_model(dsn)
    vectors = fetch_vectors(dsn, MODEL_KEY)
    result.postings = len(vectors)
    for member_id in members:
        try:
            result.changed += _score_member(dsn, member_id, vectors, salary, now.year)
        except _ERRORS as exc:
            result.failed[member_id] = type(exc).__name__
            log_error(
                logger, "[RECOMMEND_SCORE_MEMBER_FAILED]", exc, member_id=member_id
            )


def _score_member(
    dsn: str,
    member_id: int,
    vectors: Mapping[int, PostingVectors],
    salary: Optional[SalaryModel],
    year: int,
) -> int:
    member = fetch_member(dsn, member_id)
    postings = fetch_postings(dsn, member_id, vectors)
    scores = score_postings(postings, member, salary, year)
    readiness = read_readiness(postings, member)
    return save_predictions(
        dsn,
        member_id,
        [
            Prediction(score.job_summary_id, score.scores, score.evidence, ready)
            for score, ready in zip(scores, readiness, strict=True)
        ],
    )


def _train_salary_daily(dsn: str, now: datetime, result: ScoreResult) -> None:
    since = now.replace(hour=_TRAIN_HOUR, minute=0, second=0, microsecond=0)
    if now < since or is_salary_trained_since(dsn, since):
        return
    trained = train_salary(fetch_companies(dsn), now.year)
    if trained is None:
        return
    save_salary_model(dsn, trained)
    result.salary = {
        **trained.validation._asdict(),
        "is_used": trained.validation.is_better,
    }


def judge_scores(result: ScoreResult) -> Judgement:
    checks = (
        (
            result.is_failed,
            Incident(
                FAILED,
                # 공개 장애 기록에 메시지가 나가 회원 번호는 detail 에만 둠
                "공고의 추천 점수를 계산하지 못했어요. 목록은 마지막 점수로 정렬돼요.",
                {"error_type": result.error_type, "failed": result.failed},
            ),
        ),
        (
            result.interrupted,
            Incident(
                INTERRUPTED, "이전 추천 점수 계산이 끝나지 않고 멈춰 있었어요.", {}
            ),
        ),
    )
    return Judgement(
        found=[incident for broken, incident in checks if broken],
        healthy=[CRASHED, *(item.type for broken, item in checks if not broken)],
    )
