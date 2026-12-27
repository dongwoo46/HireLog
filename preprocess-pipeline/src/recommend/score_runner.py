# src/recommend/score_runner.py
#
# 저장된 벡터와 회사 값으로 공고의 추천 점수를 매기는 한 회차. 문장 모델은 올리지 않음

import logging
import time
from dataclasses import dataclass, field
from datetime import datetime
from typing import Any, Dict, List, Mapping, NamedTuple, Optional, Tuple

import psycopg

from crawl.run_report import Incident, Judgement, RunStatus
from crawl.run_repository import finish_run, resolve_incidents, start_run
from recommend.embedding_model import MODEL_KEY
from recommend.memory import available_memory_mb, peak_memory_mb
from recommend.readiness import read_readiness
from recommend.safe_log import log_error
from recommend.salary_model import SalaryModel, train_salary
from recommend.score_job import (
    ALL_INCIDENTS,
    CRASHED,
    FAILED,
    INTERRUPTED,
    JOB_NAME,
    MEMORY_LOW,
    SALARY_FAILED,
    TASTE_REVERTED,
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
from recommend.taste_apply import apply_taste
from recommend.taste_repository import TasteUpdate, fetch_taste_source

logger = logging.getLogger(__name__)

# 연봉 모델은 하루 한 번. 이 시각이 지난 첫 회차가 학습
_TRAIN_HOUR = 5
# 공고 1만 건의 줄 벡터가 약 300MB. 나머지는 API 와 수집기의 몫
MIN_AVAILABLE_MB = 1000
_ERRORS = (psycopg.Error, ArithmeticError, LookupError, RuntimeError, ValueError)


@dataclass
class ScoreResult:
    members: int = 0
    postings: int = 0
    # 새 행을 남긴 공고 수
    changed: int = 0
    seconds: int = 0
    available_before_mb: Optional[int] = None
    peak_memory_mb: int = 0
    # 이번 회차에 학습했을 때만. 회사 수와 오차
    salary: Optional[Dict[str, Any]] = None
    # 학습만 실패함. 점수는 쓰던 모델로 계산
    salary_error_type: Optional[str] = None
    # 예외 메시지에는 DSN 이나 저장하려던 값이 실릴 수 있어 종류만 저장
    error_type: Optional[str] = None
    interrupted: bool = False
    # 배운 취향을 쓰지 않은 회원 번호
    reverted: List[int] = field(default_factory=list)
    # 실패한 회원 번호와 예외 종류
    failed: Dict[int, str] = field(default_factory=dict)

    @property
    def is_memory_low(self) -> bool:
        before = self.available_before_mb
        return before is not None and before < MIN_AVAILABLE_MB

    @property
    def is_failed(self) -> bool:
        return bool(self.error_type or self.failed)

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
    result = ScoreResult(
        members=len(members),
        interrupted=run.interrupted,
        available_before_mb=available_memory_mb(),
    )
    started = time.monotonic()
    if not result.is_memory_low:
        _score_safely(dsn, members, result)
    result.seconds = round(time.monotonic() - started)
    result.peak_memory_mb = peak_memory_mb()

    failed = result.is_memory_low or result.is_failed
    status = RunStatus.FAILED if failed else RunStatus.SUCCEEDED
    finish_run(dsn, run.run_id, status, result.metrics(), judge_scores(result))
    logger.info("[RECOMMEND_SCORE_DONE]", extra=result.metrics())


def _score_safely(dsn: str, members: List[int], result: ScoreResult) -> None:
    try:
        _score_members(dsn, members, result)
    except _ERRORS as exc:
        result.error_type = type(exc).__name__
        log_error(logger, "[RECOMMEND_SCORE_FAILED]", exc)


def _score_members(dsn: str, members: List[int], result: ScoreResult) -> None:
    now = datetime.now()
    try:
        _train_salary_daily(dsn, now, result)
    except _ERRORS as exc:
        result.salary_error_type = type(exc).__name__
        log_error(logger, "[RECOMMEND_SALARY_TRAIN_FAILED]", exc)
    salary = fetch_salary_model(dsn)
    vectors = fetch_vectors(dsn, MODEL_KEY)
    result.postings = len(vectors)
    for member_id in members:
        try:
            saved = _score_member(dsn, member_id, vectors, salary, now)
            result.changed += saved.changed
            if saved.is_reverted:
                result.reverted.append(member_id)
        except _ERRORS as exc:
            result.failed[member_id] = type(exc).__name__
            log_error(
                logger, "[RECOMMEND_SCORE_MEMBER_FAILED]", exc, member_id=member_id
            )


class _Saved(NamedTuple):
    changed: int
    is_reverted: bool


def _score_member(
    dsn: str,
    member_id: int,
    vectors: Mapping[int, PostingVectors],
    salary: Optional[SalaryModel],
    now: datetime,
) -> _Saved:
    # 가장 먼저 읽음. 뒤에 읽은 회사 단계가 더 새것이면 다음 확인이 다시 계산함
    source = fetch_taste_source(dsn, member_id)
    member = fetch_member(dsn, member_id)
    postings = fetch_postings(dsn, member_id, vectors)
    scores = score_postings(postings, member, salary, now.year)
    readiness = read_readiness(postings, member)
    learned = apply_taste(postings, scores, source, now)
    changed = save_predictions(
        dsn,
        member_id,
        [
            Prediction(score, ready)
            for score, ready in zip(learned.scores, readiness, strict=True)
        ],
        TasteUpdate(learned.new, source.saved.created_at if source.saved else None),
    )
    return _Saved(changed, learned.is_reverted)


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
    checks = [*_failures(result), *_warnings(result)]
    # 계산하지 못한 회차는 앞서 난 실패나 되돌림이 나았는지 모름
    unknown = {TASTE_REVERTED} if result.is_failed else set()
    return Judgement(
        found=[incident for broken, incident in checks if broken],
        healthy=[CRASHED]
        if result.is_memory_low
        else [
            CRASHED,
            *(
                item.type
                for broken, item in checks
                if not broken and item.type not in unknown
            ),
        ],
    )


# 공개 장애 기록에 메시지가 나가 수치와 회원 번호는 detail 에만 둠
def _failures(result: ScoreResult) -> List[Tuple[bool, Incident]]:
    return [
        (
            result.is_memory_low,
            Incident(
                MEMORY_LOW,
                "서버에 남은 메모리가 적어 추천 점수를 계산하지 않았어요.",
                {
                    "available_mb": result.available_before_mb,
                    "min_mb": MIN_AVAILABLE_MB,
                },
            ),
        ),
        (
            result.is_failed,
            Incident(
                FAILED,
                "공고의 추천 점수를 계산하지 못했어요. 목록은 마지막 점수로 정렬돼요.",
                {"error_type": result.error_type, "failed": result.failed},
            ),
        ),
    ]


def _warnings(result: ScoreResult) -> List[Tuple[bool, Incident]]:
    return [
        (
            result.salary_error_type is not None,
            Incident(
                SALARY_FAILED,
                "연봉 모델을 학습하지 못했어요. 추천 점수는 앞서 학습한 모델로 계산했어요.",
                {"error_type": result.salary_error_type},
            ),
        ),
        (
            bool(result.reverted),
            Incident(
                TASTE_REVERTED,
                "별점으로 배운 추천이 배우기 전보다 별점을 잘 맞히지 못해 처음 점수로 되돌렸어요.",
                {"members": result.reverted},
            ),
        ),
        (
            result.interrupted,
            Incident(
                INTERRUPTED, "이전 추천 점수 계산이 끝나지 않고 멈춰 있었어요.", {}
            ),
        ),
    ]
