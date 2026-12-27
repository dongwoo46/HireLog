# src/crawl/recheck_runner.py
#
# 저장한 공고를 회차마다 조금씩 다시 읽어 마감과 내용 변경을 기록

import logging
import time
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional, Set

import psycopg

from crawl.content_hash import content_hash
from crawl.detail_runner import BROKEN_POSTING_ERRORS, job_id_of, to_record
from crawl.recheck_repository import (
    Checked,
    RecheckTarget,
    fetch_recheck_targets,
    record_check_failure,
    record_gone,
    save_checked,
)
from crawl.wanted_collector import (
    DETAIL_INTERVAL_MS,
    CollectBlockedError,
    DetailUnavailableError,
    collect_details,
)
from crawl.wanted_detail_parser import parse_wanted_detail

logger = logging.getLogger("crawl.recheck_runner")

# 2026-12-27 실측 값. 그 밖의 값은 마감으로 바꾸지 않고 장애로 남김
OPEN_STATUS = "active"
CLOSED_STATUS = "close"


@dataclass
class RecheckResult:
    checked: int = 0
    changed: int = 0
    closed: int = 0
    failed: int = 0
    # 사라진 페이지(404·410). 내려간 공고라 장애가 아님
    gone: int = 0
    # 다른 공고를 못 읽어 내려간 것인지 주소가 바뀐 것인지 모르는 404·410
    gone_unjudged: int = 0
    failures: Dict[str, int] = field(default_factory=dict)
    unknown_statuses: Set[str] = field(default_factory=set)
    # 재확인 단계 전체를 멈춘 예외. DSN 비밀번호가 메시지에 실릴 수 있어 종류만 저장
    error_type: Optional[str] = None

    def metrics(self) -> Dict[str, Any]:
        return {**vars(self), "unknown_statuses": sorted(self.unknown_statuses)}


class _RecheckVisitor:
    """한 회차의 재확인 결과를 저장하고 센다."""

    def __init__(
        self, dsn: str, targets: Dict[str, RecheckTarget], result: RecheckResult
    ):
        self._dsn = dsn
        self._targets = targets
        self._result = result
        # 아직 결과가 안 나온 공고. 차단되면 맨 앞을 읽던 공고로 봄
        self._waiting = list(targets.values())
        self.gone: List[RecheckTarget] = []

    def on_html(self, url: str, html: str) -> None:
        target = self._targets[url]
        try:
            self._store(target, html)
        except BROKEN_POSTING_ERRORS as exc:
            self.on_failure(url, exc)
            return
        self._waiting.remove(target)

    def on_failure(self, url: str, exc: Exception) -> None:
        target = self._targets[url]
        self._waiting.remove(target)
        logger.warning("[CRAWL_RECHECK_FAILED]", exc_info=exc, extra={"url": url})
        if isinstance(exc, DetailUnavailableError) and exc.gone:
            # 회차가 끝난 뒤 판정
            self.gone.append(target)
            return
        record_check_failure(self._dsn, target.snapshot_id)
        self._result.failed += 1
        name = type(exc).__name__
        self._result.failures[name] = self._result.failures.get(name, 0) + 1

    def on_blocked(self) -> None:
        """늘 막히는 공고 한 건이 다음 회차에도 맨 앞에서 나머지를 막지 않게 뒤로 미룬다."""
        if not self._waiting:
            return
        try:
            record_check_failure(self._dsn, self._waiting[0].snapshot_id)
        except psycopg.Error as db_error:
            # 여기서 던지면 차단이 가려짐. 관리자에게는 RECHECK_FAILED 로 알림
            self._result.error_type = type(db_error).__name__
            logger.warning(
                "[CRAWL_RECHECK_RECORD_FAILED]",
                extra={"error_type": self._result.error_type},
            )

    def _store(self, target: RecheckTarget, html: str) -> None:
        detail = parse_wanted_detail(html, job_id_of(target.url))
        status = detail.payload.get("status")
        new_hash = content_hash(detail.payload)
        # 저장한 raw_hash 와 비교하면 비교 항목을 더한 날 모든 공고가 바뀐 것으로 나옴
        previous = content_hash(target.detail.get("payload") or {})
        checked = Checked(
            raw_hash=new_hash,
            record=to_record(detail),
            changed=new_hash != previous,
            closed=status == CLOSED_STATUS,
        )
        save_checked(self._dsn, target, checked)
        self._count(checked, status)

    def _count(self, checked: Checked, status: Any) -> None:
        self._result.checked += 1
        self._result.changed += checked.changed
        self._result.closed += checked.closed
        if status not in (OPEN_STATUS, CLOSED_STATUS):
            self._result.unknown_statuses.add(str(status))


def run_rechecks(dsn: str, limit: int, other_read: bool, result: RecheckResult) -> None:
    """
    7일 넘게 확인하지 않은 공고를 최대 limit 건 다시 읽는다.

    other_read 는 이번 회차에 다른 공고가 읽혔는지다. 아무것도 못 읽은 회차의 404 는
    주소가 바뀐 것일 수 있어 마감 횟수로 세지 않는다.

    도중에 차단돼 예외로 끝나도 그때까지의 결과가 result 에 남는다.
    """
    targets = {target.url: target for target in fetch_recheck_targets(dsn, limit)}
    if not targets:
        return
    visitor = _RecheckVisitor(dsn, targets, result)
    # 직전에 읽은 페이지와의 간격
    time.sleep(DETAIL_INTERVAL_MS // 1000)
    try:
        collect_details(list(targets), visitor.on_html, visitor.on_failure)
    except CollectBlockedError:
        visitor.on_blocked()
        raise
    _settle_gone(dsn, visitor.gone, other_read or result.checked > 0, result)
    logger.info("[CRAWL_RECHECK_DONE]", extra=result.metrics())


def _settle_gone(
    dsn: str, gone: List[RecheckTarget], can_judge: bool, result: RecheckResult
) -> None:
    result.gone += len(gone)
    if not gone:
        return
    if can_judge:
        record_gone(dsn, [target.snapshot_id for target in gone])
        return
    result.gone_unjudged = len(gone)
    for target in gone:
        record_check_failure(dsn, target.snapshot_id)
