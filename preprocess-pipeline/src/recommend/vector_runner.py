# src/recommend/vector_runner.py
#
# 새 공고의 줄별 벡터 계산 한 회차. 실행 기록은 pipeline_run, 실패는 system_incident

import logging
import time
from dataclasses import dataclass
from typing import Any, Dict, List, Optional

import psycopg

from crawl.run_report import Incident, Judgement, RunStatus
from crawl.run_repository import finish_run, start_run
from recommend.embedding_model import MODEL_NAME, Encoder, load_encoder
from recommend.jd_lines import split_lines
from recommend.memory import available_memory_mb, peak_memory_mb
from recommend.safe_log import log_error
from recommend.vector_repository import (
    SECTION_REQUIREMENT,
    SECTION_RESPONSIBILITY,
    LineVector,
    VectorTarget,
    fetch_vector_targets,
    save_vectors,
)

logger = logging.getLogger(__name__)

# Spring 의 RECOMMEND_VECTOR 와 같은 값
JOB_NAME = "recommend-vector"
# 모델을 올린 프로세스가 최대 816MB(실측 26-12-27). 나머지는 API 와 수집기의 몫
MIN_AVAILABLE_MB = 1500

_BATCH_SIZE = 50
# 저장해도 계속 대상으로 나오는 공고가 있을 때 끝없이 돌지 않게 함
_MAX_BATCHES = 100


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

    @property
    def is_memory_low(self) -> bool:
        before = self.available_before_mb
        return before is not None and before < MIN_AVAILABLE_MB

    def metrics(self) -> Dict[str, Any]:
        return dict(self.__dict__)


def run_vectors(dsn: str) -> None:
    """벡터가 없는 공고를 모두 계산. 계산할 공고가 없으면 기록 없이 끝냄."""
    targets = fetch_vector_targets(dsn, MODEL_NAME, _BATCH_SIZE)
    if not targets:
        logger.info("[RECOMMEND_VECTOR_NOTHING_TO_DO]")
        return

    run = start_run(dsn, JOB_NAME)
    result = VectorResult(
        interrupted=run.interrupted, available_before_mb=available_memory_mb()
    )
    started = time.monotonic()
    if not result.is_memory_low:
        _compute_safely(dsn, targets, result)
    result.seconds = round(time.monotonic() - started)
    result.peak_memory_mb = peak_memory_mb()

    failed = result.is_memory_low or result.error_type is not None
    status = RunStatus.FAILED if failed else RunStatus.SUCCEEDED
    finish_run(dsn, run.run_id, status, result.metrics(), judge_vectors(result))
    logger.info("[RECOMMEND_VECTOR_DONE]", extra=result.metrics())


def _compute_safely(
    dsn: str, targets: List[VectorTarget], result: VectorResult
) -> None:
    try:
        _compute(dsn, targets, result)
    except (psycopg.Error, OSError, RuntimeError, ValueError) as exc:
        result.error_type = type(exc).__name__
        log_error(logger, "[RECOMMEND_VECTOR_FAILED]", exc)


def _compute(dsn: str, targets: List[VectorTarget], result: VectorResult) -> None:
    encode = load_encoder()
    for _ in range(_MAX_BATCHES):
        for target in targets:
            lines = _encode_posting(encode, target)
            save_vectors(dsn, MODEL_NAME, target, lines)
            result.saved += 1
            result.lines += len(lines)
        _note_memory(result)
        targets = fetch_vector_targets(dsn, MODEL_NAME, _BATCH_SIZE)
        if not targets:
            return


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
                "MEMORY_LOW",
                f"서버 메모리가 {result.available_before_mb}MB 만 남아 공고 벡터를 계산하지 않았어요.",
                {
                    "available_mb": result.available_before_mb,
                    "min_mb": MIN_AVAILABLE_MB,
                },
            ),
        ),
        (
            result.error_type is not None,
            Incident(
                "VECTOR_FAILED",
                f"공고 벡터 계산이 오류로 멈췄어요: {result.error_type}",
                {"error_type": result.error_type, "saved": result.saved},
            ),
        ),
        (
            result.interrupted,
            Incident(
                "RUN_INTERRUPTED",
                "이전 공고 벡터 계산이 끝나지 않고 멈춰 있었어요.",
                {},
            ),
        ),
    )
    return Judgement(
        found=[incident for broken, incident in checks if broken],
        healthy=[incident.type for broken, incident in checks if done and not broken],
    )
