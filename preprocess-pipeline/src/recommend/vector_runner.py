# src/recommend/vector_runner.py
#
# 새 공고의 줄별 벡터 계산 한 회차. 실행 기록은 pipeline_run, 실패는 system_incident

import logging
import time
from dataclasses import dataclass, field
from typing import Any, Callable, Dict, List, Optional, Set

import numpy as np
import psycopg

from crawl.run_report import Incident, Judgement, RunStatus
from crawl.run_repository import finish_run, resolve_incidents, start_run
from recommend.embedding_model import MODEL_KEY, Encoder, load_encoder
from recommend.jd_lines import split_lines
from recommend.memory import available_memory_mb, peak_memory_mb
from recommend.safe_log import log_error
from recommend.vector_job import (
    ALL_INCIDENTS,
    CRASHED,
    FAILED,
    INTERRUPTED,
    JOB_NAME,
    MEMORY_LOW,
)
from recommend.vector_repository import (
    SECTION_REQUIREMENT,
    SECTION_RESPONSIBILITY,
    LineVector,
    VectorTarget,
    fetch_vector_targets,
    save_vectors,
)

logger = logging.getLogger(__name__)

# 모델을 올린 프로세스가 최대 816MB(실측 26-12-27). 나머지는 API 와 수집기의 몫
MIN_AVAILABLE_MB = 1500

_BATCH_SIZE = 50
# 첫 회차 1,032건에 17분(26-12-28 운영). 이만큼 읽을 때마다 점수를 매겨 새 공고의 추천을 먼저 보임
_CHUNK_SIZE = 200
# 이만큼 실패하면 공고가 아니라 모델이나 DB 의 문제로 봄
_MAX_FAILED = 20
# 공고 하나의 글이나 값 때문에 나는 오류. 연결이 끊긴 것은 여기에 넣지 않음
_POSTING_ERRORS = (psycopg.DataError, psycopg.IntegrityError, RuntimeError, ValueError)


@dataclass
class VectorResult:
    saved: int = 0
    lines: int = 0
    seconds: int = 0
    available_before_mb: Optional[int] = None
    available_lowest_mb: Optional[int] = None
    peak_memory_mb: int = 0
    # DSN 비밀번호가 메시지에 실릴 수 있어 예외 종류만 저장
    error_type: Optional[str] = None
    interrupted: bool = False
    # 실패한 공고 번호와 예외 종류
    failed: Dict[int, str] = field(default_factory=dict)

    @property
    def is_memory_low(self) -> bool:
        before = self.available_before_mb
        return before is not None and before < MIN_AVAILABLE_MB

    def metrics(self) -> Dict[str, Any]:
        return dict(self.__dict__)


def run_vectors(dsn: str, on_chunk: Callable[[], None] = lambda: None) -> None:
    """
    벡터가 없는 공고를 모두 계산. 계산할 공고가 없으면 기록 없이 끝냄

    on_chunk 는 읽을 공고가 남은 채 _CHUNK_SIZE 건을 저장할 때마다 부름
    """
    targets = fetch_vector_targets(dsn, MODEL_KEY, _BATCH_SIZE)
    if not targets:
        resolve_incidents(dsn, JOB_NAME, ALL_INCIDENTS)
        logger.info("[RECOMMEND_VECTOR_NOTHING_TO_DO]")
        return

    run = start_run(dsn, JOB_NAME)
    result = VectorResult(
        interrupted=run.interrupted, available_before_mb=available_memory_mb()
    )
    started = time.monotonic()
    if not result.is_memory_low:
        _compute_safely(dsn, targets, result, on_chunk)
    result.seconds = round(time.monotonic() - started)
    result.peak_memory_mb = peak_memory_mb()

    failed = result.is_memory_low or result.error_type is not None
    status = RunStatus.FAILED if failed else RunStatus.SUCCEEDED
    finish_run(dsn, run.run_id, status, result.metrics(), judge_vectors(result))
    logger.info("[RECOMMEND_VECTOR_DONE]", extra=result.metrics())


def _compute_safely(
    dsn: str,
    targets: List[VectorTarget],
    result: VectorResult,
    on_chunk: Callable[[], None],
) -> None:
    try:
        _compute(dsn, targets, result, on_chunk)
    except (psycopg.Error, OSError, RuntimeError, ValueError) as exc:
        result.error_type = type(exc).__name__
        log_error(logger, "[RECOMMEND_VECTOR_FAILED]", exc)


def _compute(
    dsn: str,
    targets: List[VectorTarget],
    result: VectorResult,
    on_chunk: Callable[[], None],
) -> None:
    encode = load_encoder()
    next_chunk = _CHUNK_SIZE
    # 저장하지 못한 공고가 계속 앞에 나와 나머지를 막지 않게 뺌
    seen: Set[int] = set()
    while targets and len(result.failed) < _MAX_FAILED:
        for target in targets:
            seen.add(target.job_summary_id)
            _save_posting(dsn, encode, target, result)
            if len(result.failed) >= _MAX_FAILED:
                break
        _note_memory(result)
        targets = fetch_vector_targets(dsn, MODEL_KEY, _BATCH_SIZE, seen)
        if targets and result.saved >= next_chunk:
            next_chunk = result.saved + _CHUNK_SIZE
            on_chunk()
    if targets:
        result.error_type = "TooManyFailures"


def _save_posting(
    dsn: str, encode: Encoder, target: VectorTarget, result: VectorResult
) -> None:
    """공고 하나. 실패하면 번호와 종류를 남기고 다음 공고로 넘어감."""
    try:
        lines = _encode_posting(encode, target)
        save_vectors(dsn, MODEL_KEY, target, lines)
    except _POSTING_ERRORS as exc:
        result.failed[target.job_summary_id] = type(exc).__name__
        log_error(
            logger,
            "[RECOMMEND_VECTOR_POSTING_FAILED]",
            exc,
            job_summary_id=target.job_summary_id,
        )
    else:
        result.saved += 1
        result.lines += len(lines)


def _encode_posting(encode: Encoder, target: VectorTarget) -> List[LineVector]:
    texts = [
        (section, line_no, line)
        for section, text in (
            (SECTION_RESPONSIBILITY, target.responsibilities),
            (SECTION_REQUIREMENT, target.requirements),
        )
        for line_no, line in enumerate(split_lines(text, target.title))
    ]
    vectors = encode([line for _, _, line in texts])
    if not np.isfinite(vectors).all():
        raise ValueError("vector is not finite")
    return [
        LineVector(section, line_no, vector.tolist())
        for (section, line_no, _), vector in zip(texts, vectors, strict=True)
    ]


def _note_memory(result: VectorResult) -> None:
    available = available_memory_mb()
    if available is not None:
        lowest = result.available_lowest_mb
        result.available_lowest_mb = min(available, lowest or available)


def judge_vectors(result: VectorResult) -> Judgement:
    done = not result.is_memory_low and result.error_type is None
    checks = (
        (
            result.is_memory_low,
            Incident(
                MEMORY_LOW,
                # 공개 장애 기록에 메시지가 나가 수치는 detail 에만 둠
                "서버에 남은 메모리가 적어 공고 벡터를 계산하지 않았어요.",
                {
                    "available_mb": result.available_before_mb,
                    "min_mb": MIN_AVAILABLE_MB,
                },
            ),
        ),
        (
            result.error_type is not None or bool(result.failed),
            Incident(
                FAILED,
                f"공고 벡터 계산이 오류로 멈췄어요: {result.error_type}"
                if result.error_type
                else f"벡터를 계산하지 못한 공고가 {len(result.failed)}건 있어요.",
                {"error_type": result.error_type, "failed": result.failed},
            ),
        ),
        (
            result.interrupted,
            Incident(
                INTERRUPTED,
                "이전 공고 벡터 계산이 끝나지 않고 멈춰 있었어요.",
                {},
            ),
        ),
    )
    return Judgement(
        found=[incident for broken, incident in checks if broken],
        healthy=[
            CRASHED,
            *(incident.type for broken, incident in checks if not broken),
        ]
        if done
        else [],
    )
