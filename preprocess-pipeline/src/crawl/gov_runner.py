# src/crawl/gov_runner.py
#
# 정부 출처 하나의 한 회차. 회사마다 찾아 저장하고 실행과 장애를 기록

import logging
import os
from dataclasses import dataclass, field
from datetime import date
from typing import Any, Callable, Dict, FrozenSet, List, Optional

import psycopg

from crawl.database import read_dsn
from crawl.gov_client import GovApiError, GovApiStoppedError, GovSchemaChangedError
from crawl.gov_repository import (
    SOURCE_CHOSEN,
    GovTarget,
    Lookup,
    fetch_gov_targets,
    record_gov_failure,
    save_gov_data,
    save_no_match,
    withdraw_gov_data,
)
from crawl.run_report import Incident, Judgement, RunStatus
from crawl.run_repository import finish_run, start_run

logger = logging.getLogger("crawl.gov_runner")

# 가장 많이 부르는 국민연금이 처음 읽는 회사에 25번쯤. 기능 하나가 하루 5,760번이라 한도 10,000번 안
MAX_COMPANIES = 20
# 이미 장애로 알린 회사의 반복 실패를 가르는 수
_MAX_ALERT_ATTEMPTS = 3
_MIN_LOOKUPS_TO_JUDGE = 10
_MIN_SCHEMA_FAILURES = 3
# 원티드 값과 안 맞아 거둘 때 남기는 이유. API 의 CompanyNoMatchReason 값
_MISMATCHED = "NO_EVIDENCE"

# 회사 한 곳의 값이 예상과 다를 때 나는 예외
_BROKEN_COMPANY_ERRORS = (
    GovApiError,
    AttributeError,
    TypeError,
    LookupError,
    ValueError,
)


@dataclass(frozen=True)
class GovSource:
    # 저장하는 출처 이름이자 장애 종류의 앞부분
    code: str
    label: str
    job_name: str
    # 인증키가 든 환경변수. 키 없이 받는 출처면 None
    key_name: Optional[str]
    # 대조할 값을 주는 출처. 이 값을 모은 회사만 읽음
    basis: str
    open_client: Callable[[str], Any]
    lookup: Callable[[Any, GovTarget, date], Lookup]
    # 이 출처에 자료가 없는 것이 정상인 이유. 확인 실패로 세지 않음
    absent_reasons: FrozenSet[str] = frozenset()
    # 그중 끝까지 조회해야 나오는 이유. 조회가 된다는 근거
    read_reasons: FrozenSet[str] = frozenset()
    # 파일 하나를 통째로 받는 출처. 한 회사라도 찾아봤으면 쓰는 항목이 모두 있다는 근거
    is_single_file: bool = False


@dataclass
class GovResult:
    saved: int = 0
    # 앞서 확인한 회사를 다시 읽었고 새로 더한 것이 없음. 자료에서 사라져도 여기에 셈
    unchanged: int = 0
    no_match: Dict[str, int] = field(default_factory=dict)
    # no_match 중 앞서도 못 찾았던 회사 수. 사유가 정상 부재인 회사는 세지 않음
    still_unmatched: int = 0
    failed: int = 0
    failed_again: int = 0
    failures: Dict[str, int] = field(default_factory=dict)
    # 키나 한도 문제, 또는 파일을 받지 못해 회차를 멈춘 이유
    stopped: Optional[str] = None
    schema_changed: Optional[str] = None
    # 쓰는 항목이 빠진 회사 수와 마지막 이유
    schema_failed: int = 0
    schema_error: Optional[str] = None
    # DSN 비밀번호가 메시지에 실릴 수 있어 예외 종류만 저장
    error_type: Optional[str] = None
    # 앞 회차가 끝을 기록하지 못하고 멈춤
    interrupted: bool = False

    @property
    def succeeded(self) -> bool:
        return not (self.stopped or self.schema_changed or self.error_type)

    def count_unmatched(self, absent_reasons: FrozenSet[str]) -> int:
        """자료가 없는 것이 정상인 회사를 뺀 확인 실패"""
        return sum(
            count
            for reason, count in self.no_match.items()
            if reason not in absent_reasons
        )

    def looks_changed(self, absent_reasons: FrozenSet[str]) -> bool:
        """끝까지 읽은 회사가 없고 항목이 빠진 회사가 더 많음. «이름 없음» 은 항목이 그대로라는 근거가 아님"""
        has_read = bool(self.saved or self.unchanged)
        other_failures = sum(self.failures.values()) - self.schema_failed
        # 자료가 있는 회사 한두 곳의 문제를 구조 변경으로 알리지 않음
        ignored = (
            absent_reasons
            if self.schema_failed >= _MIN_SCHEMA_FAILURES
            else frozenset()
        )
        others = self.count_unmatched(ignored) + other_failures
        return not has_read and self.schema_failed > others

    def metrics(self) -> Dict[str, Any]:
        return dict(vars(self))


def run_gov_source(source: GovSource) -> None:
    """읽을 회사가 있을 때만 한 회차를 돌고 결과와 장애를 기록한다."""
    dsn = read_dsn()
    targets = (
        fetch_gov_targets(dsn, source.code, source.basis, MAX_COMPANIES) if dsn else []
    )
    if not targets:
        return
    started = start_run(dsn, source.job_name)
    result = GovResult(interrupted=started.interrupted)
    key = os.environ.get(source.key_name, "").strip() if source.key_name else ""
    if key or source.key_name is None:
        _Round(dsn, source, key, result).read(targets)
    else:
        logger.error(
            "[GOV_KEY_MISSING]",
            extra={"source": source.code, "setting": source.key_name},
        )
        result.stopped = f"{source.key_name} is empty"
    finish_run(
        dsn,
        started.run_id,
        RunStatus.SUCCEEDED if result.succeeded else RunStatus.FAILED,
        result.metrics(),
        judge_gov(source, result),
    )
    logger.info("[GOV_DONE]", extra={"source": source.code, **result.metrics()})


class _Round:
    """한 출처의 회차. 회사마다 읽고 저장하며 결과를 센다."""

    def __init__(self, dsn: str, source: GovSource, key: str, result: GovResult):
        self._dsn = dsn
        self._source = source
        self._client = source.open_client(key)
        self._today = date.today()
        self._result = result

    def read(self, targets: List[GovTarget]) -> None:
        result = self._result
        try:
            for target in targets:
                self._read_target(target)
                if (
                    result.schema_failed >= _MIN_SCHEMA_FAILURES
                    and result.looks_changed(self._source.absent_reasons)
                ):
                    break
            if result.looks_changed(self._source.absent_reasons):
                result.schema_changed = result.schema_error
                logger.error(
                    "[GOV_SCHEMA_CHANGED]",
                    extra=self._context(reason=result.schema_changed),
                )
        except GovApiStoppedError as exc:
            logger.exception("[GOV_STOPPED]", extra=self._context())
            result.stopped = str(exc)
        except psycopg.Error as exc:
            result.error_type = type(exc).__name__
            self._log_error_type("[GOV_DB_FAILED]", exc)

    def _context(self, **fields: Any) -> Dict[str, Any]:
        return {"source": self._source.code, **fields}

    def _log_error_type(self, event: str, error: Exception) -> None:
        """DB 예외 메시지에는 DSN 비밀번호나 저장하려던 값이 실릴 수 있어 종류만 기록한다."""
        logger.error(event, extra=self._context(error_type=type(error).__name__))

    def _read_target(self, target: GovTarget) -> None:
        try:
            self._save(target, self._source.lookup(self._client, target, self._today))
        except GovSchemaChangedError as exc:
            logger.warning(
                "[GOV_FIELD_MISSING]",
                exc_info=True,
                extra=self._context(profile_id=target.profile_id),
            )
            self._record_failure(target, exc, f"{type(exc).__name__}: {exc}")
            self._result.schema_failed += 1
            self._result.schema_error = str(exc)
        except psycopg.DataError as exc:
            self._log_error_type("[GOV_COMPANY_SAVE_FAILED]", exc)
            self._record_failure(target, exc, type(exc).__name__)
        except _BROKEN_COMPANY_ERRORS as exc:
            logger.warning(
                "[GOV_COMPANY_FAILED]",
                exc_info=True,
                extra=self._context(profile_id=target.profile_id),
            )
            self._record_failure(target, exc, f"{type(exc).__name__}: {exc}")

    def _save(self, target: GovTarget, found: Lookup) -> None:
        code = self._source.code
        for source in found.also_withdrawn:
            withdraw_gov_data(self._dsn, target.profile_id, source, _MISMATCHED)
        self._save_own(target, code, found)
        # 마지막에 지움. 먼저 지우면 중간에 멈췄을 때 잘못 저장한 값을 다시 대조하지 못함
        if found.rejects_chosen:
            withdraw_gov_data(self._dsn, target.profile_id, SOURCE_CHOSEN, _MISMATCHED)

    def _save_own(self, target: GovTarget, code: str, found: Lookup) -> None:
        if found.payload is not None:
            payloads = {code: found.payload, **found.derived}
            save_gov_data(self._dsn, target.profile_id, payloads)
            if found.unchanged:
                self._result.unchanged += 1
            else:
                self._result.saved += 1
        elif found.reason:
            forget = withdraw_gov_data if found.withdrawn else save_no_match
            forget(self._dsn, target.profile_id, code, found.reason)
            _count(self._result.no_match, found.reason)
            if target.was_unmatched and found.reason not in self._source.absent_reasons:
                self._result.still_unmatched += 1

    def _record_failure(
        self, target: GovTarget, error: Exception, message: str
    ) -> None:
        attempts = record_gov_failure(
            self._dsn, target.profile_id, self._source.code, message
        )
        _count(self._result.failures, type(error).__name__)
        if attempts > _MAX_ALERT_ATTEMPTS:
            self._result.failed_again += 1
        else:
            self._result.failed += 1


def judge_gov(source: GovSource, result: GovResult) -> Judgement:
    # 매일 다시 찾는 회사가 새로 찾은 회사의 판정을 헛울리지 않게 뺌
    looked_up = result.count_unmatched(source.absent_reasons) - result.still_unmatched
    checks = (
        (
            bool(result.stopped or result.error_type)
            or (result.failed > 0 and not result.schema_changed),
            _failure_incident(source, result),
        ),
        (
            result.schema_changed is not None,
            Incident(
                f"{source.code}_SCHEMA_CHANGED",
                f"{source.label} 응답에서 쓰는 항목이 사라졌어요: {result.schema_changed}",
                {"reason": result.schema_changed},
            ),
        ),
        (
            result.saved == 0 and looked_up >= _MIN_LOOKUPS_TO_JUDGE,
            _match_incident(source, result, looked_up),
        ),
        (
            result.interrupted,
            Incident(
                "RUN_INTERRUPTED",
                f"이전 {source.label} 조회가 끝나지 않고 멈춰 있었어요.",
                {},
            ),
        ),
    )
    return Judgement(
        found=[incident for broken, incident in checks if broken],
        healthy=[
            incident.type
            for broken, incident in checks
            if not broken and _is_healthy(source, result, incident.type)
        ],
    )


def _is_healthy(source: GovSource, result: GovResult, incident_type: str) -> bool:
    if result.saved:
        return True
    # 새 값이 없어도 끝까지 읽었으면 조회는 되는 것. 회사 확인과 구조는 새로 저장한 회사로만 판단
    absent = bool(source.read_reasons & result.no_match.keys())
    if incident_type == f"{source.code}_FAILED":
        # 되풀이해 실패하는 회사가 있으면 «보고서 없음» 만으로 풀지 않음
        return bool(result.unchanged) or (absent and not result.failed_again)
    if incident_type == f"{source.code}_SCHEMA_CHANGED":
        return source.is_single_file and bool(result.unchanged or result.no_match)
    return incident_type == "RUN_INTERRUPTED" and (bool(result.unchanged) or absent)


def _match_incident(source: GovSource, result: GovResult, looked_up: int) -> Incident:
    return Incident(
        f"{source.code}_MATCH_LOW",
        f"{source.label}에서 회사 {looked_up}곳을 찾았지만 같은 회사로 확인한 곳이 없어요.",
        {"reasons": result.no_match},
    )


def _failure_incident(source: GovSource, result: GovResult) -> Incident:
    cause = result.stopped or result.error_type
    return Incident(
        f"{source.code}_FAILED",
        f"{source.label} 조회가 멈췄어요: {cause}"
        if cause
        else f"{source.label} 값을 읽거나 저장하지 못한 회사가 {result.failed}곳 있어요.",
        {"failures": result.failures, "cause": cause},
    )


def _count(counts: Dict[str, int], key: str) -> None:
    counts[key] = counts.get(key, 0) + 1
