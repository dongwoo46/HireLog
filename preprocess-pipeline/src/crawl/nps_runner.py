# src/crawl/nps_runner.py
#
# 회사마다 국민연금 사업장을 찾아 달마다 가입자 수, 고지금액, 입사, 퇴사를 저장
#
# 환경변수:
#   DATA_GO_KR_KEY  필수. 공공데이터포털 인증키(디코딩된 값)

import logging
import os
from dataclasses import dataclass, field
from datetime import date
from typing import Any, Dict, List, Optional

import psycopg

from crawl.database import read_dsn
from crawl.nps_client import (
    GovApiError,
    GovApiStoppedError,
    GovSchemaChangedError,
    NpsClient,
)
from crawl.nps_lookup import lookup_company
from crawl.nps_repository import (
    NpsTarget,
    fetch_nps_targets,
    record_nps_failure,
    save_nps,
    save_nps_no_match,
)
from crawl.run_report import Incident, Judgement, RunStatus
from crawl.run_repository import finish_run, start_run

logger = logging.getLogger("crawl.nps_runner")

JOB_NAME = "company-gov"
KEY_NAME = "DATA_GO_KR_KEY"
# 처음 읽는 회사는 25번쯤 부름. 기능 하나가 하루 5,760번이라 한도 10,000번 안
MAX_COMPANIES = 20
# 이미 장애로 알린 회사의 반복 실패를 가르는 수
_MAX_ALERT_ATTEMPTS = 3
_MIN_LOOKUPS_TO_JUDGE = 10
_MIN_SCHEMA_FAILURES = 3

# 회사 한 곳의 값이 예상과 다를 때 나는 예외
_BROKEN_COMPANY_ERRORS = (
    GovApiError,
    AttributeError,
    TypeError,
    LookupError,
    ValueError,
)


@dataclass
class NpsResult:
    saved: int = 0
    # 다시 찾았지만 새 달이 없는 회사. 사업장이 사라져도 여기에 셈
    unchanged: int = 0
    no_match: Dict[str, int] = field(default_factory=dict)
    failed: int = 0
    failed_again: int = 0
    failures: Dict[str, int] = field(default_factory=dict)
    # 키나 한도 문제로 회차를 멈춘 이유
    stopped: Optional[str] = None
    schema_changed: Optional[str] = None
    # 쓰는 항목이 빠진 회사 수
    schema_failed: int = 0
    # DSN 비밀번호가 메시지에 실릴 수 있어 예외 종류만 저장
    error_type: Optional[str] = None
    # 앞 회차가 끝을 기록하지 못하고 멈춤
    interrupted: bool = False

    @property
    def succeeded(self) -> bool:
        return not (self.stopped or self.schema_changed or self.error_type)

    @property
    def has_read(self) -> bool:
        return bool(self.saved or self.unchanged or self.no_match)

    def metrics(self) -> Dict[str, Any]:
        return dict(vars(self))


def run_nps() -> None:
    """읽을 회사가 있을 때만 한 회차를 돌고 결과와 장애를 기록한다."""
    dsn = read_dsn()
    targets = fetch_nps_targets(dsn, MAX_COMPANIES) if dsn else []
    if not targets:
        return
    started = start_run(dsn, JOB_NAME)
    result = NpsResult(interrupted=started.interrupted)
    key = os.environ.get(KEY_NAME, "").strip()
    if key:
        _read_targets(dsn, NpsClient(key), targets, result)
    else:
        logger.error("[NPS_KEY_MISSING]", extra={"setting": KEY_NAME})
        result.stopped = f"{KEY_NAME} is empty"
    finish_run(
        dsn,
        started.run_id,
        RunStatus.SUCCEEDED if result.succeeded else RunStatus.FAILED,
        result.metrics(),
        judge_nps(result),
    )
    logger.info("[NPS_DONE]", extra=result.metrics())


def _read_targets(
    dsn: str, client: NpsClient, targets: List[NpsTarget], result: NpsResult
) -> None:
    today = date.today()
    try:
        for target in targets:
            _read_target(dsn, client, target, today, result)
    except GovApiStoppedError as exc:
        logger.exception("[NPS_STOPPED]")
        result.stopped = str(exc)
    except GovSchemaChangedError as exc:
        logger.exception("[NPS_SCHEMA_CHANGED]")
        result.schema_changed = str(exc)
    except psycopg.Error as exc:
        result.error_type = type(exc).__name__
        _log_error_type("[NPS_DB_FAILED]", exc)


def _log_error_type(event: str, error: Exception) -> None:
    """DB 예외 메시지에는 DSN 비밀번호나 저장하려던 값이 실릴 수 있어 종류만 기록한다."""
    logger.error(event, extra={"error_type": type(error).__name__})


def _read_target(
    dsn: str, client: NpsClient, target: NpsTarget, today: date, result: NpsResult
) -> None:
    try:
        found = lookup_company(client, target, today)
        if found.payload is not None:
            save_nps(dsn, target.profile_id, found.payload, found.estimate)
            if found.unchanged:
                result.unchanged += 1
            else:
                result.saved += 1
        elif found.reason:
            save_nps_no_match(dsn, target.profile_id, found.reason)
            _count(result.no_match, found.reason)
    except GovSchemaChangedError as exc:
        name = type(exc).__name__
        logger.warning("[NPS_FIELD_MISSING]", exc_info=True)
        _record_failure(dsn, target, name, f"{name}: {exc}", result)
        result.schema_failed += 1
        # 한 회사만 이상하면 계속 읽고, 처음부터 모두 이상하면 구조 변경으로 멈춤
        if result.schema_failed >= _MIN_SCHEMA_FAILURES and not result.has_read:
            raise
    except psycopg.DataError as exc:
        _log_error_type("[NPS_COMPANY_SAVE_FAILED]", exc)
        _record_failure(dsn, target, type(exc).__name__, type(exc).__name__, result)
    except _BROKEN_COMPANY_ERRORS as exc:
        logger.warning(
            "[NPS_COMPANY_FAILED]",
            exc_info=True,
            extra={"profile_id": target.profile_id},
        )
        name = type(exc).__name__
        _record_failure(dsn, target, name, f"{name}: {exc}", result)


def _record_failure(
    dsn: str, target: NpsTarget, name: str, message: str, result: NpsResult
) -> None:
    attempts = record_nps_failure(dsn, target.profile_id, message)
    _count(result.failures, name)
    if attempts > _MAX_ALERT_ATTEMPTS:
        result.failed_again += 1
    else:
        result.failed += 1


def judge_nps(result: NpsResult) -> Judgement:
    looked_up = sum(result.no_match.values())
    checks = (
        (
            bool(result.stopped or result.error_type)
            or (result.failed > 0 and not result.schema_changed),
            _failure_incident(result),
        ),
        (
            result.schema_changed is not None,
            Incident(
                "NPS_SCHEMA_CHANGED",
                f"국민연금 응답에서 쓰는 항목이 사라졌어요: {result.schema_changed}",
                {"reason": result.schema_changed},
            ),
        ),
        (
            result.saved == 0 and looked_up >= _MIN_LOOKUPS_TO_JUDGE,
            Incident(
                "NPS_MATCH_LOW",
                f"회사 {looked_up}곳을 찾았지만 같은 회사로 확인한 곳이 없어요.",
                {"reasons": result.no_match},
            ),
        ),
        (
            result.interrupted,
            Incident(
                "RUN_INTERRUPTED",
                "이전 국민연금 조회가 끝나지 않고 멈춰 있었어요.",
                {},
            ),
        ),
    )
    return Judgement(
        found=[incident for broken, incident in checks if broken],
        healthy=[
            incident.type for broken, incident in checks if result.saved and not broken
        ],
    )


def _failure_incident(result: NpsResult) -> Incident:
    cause = result.stopped or result.error_type
    return Incident(
        "NPS_FAILED",
        f"국민연금 조회가 멈췄어요: {cause}"
        if cause
        else f"국민연금 값을 읽거나 저장하지 못한 회사가 {result.failed}곳 있어요.",
        {"failures": result.failures, "cause": cause},
    )


def _count(counts: Dict[str, int], key: str) -> None:
    counts[key] = counts.get(key, 0) + 1
