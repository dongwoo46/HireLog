# src/crawl/company_runner.py
#
# 공고를 낸 회사의 원티드 페이지를 회차마다 조금씩 읽어 저장

import logging
import time
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional

import psycopg

from crawl.company_repository import (
    CompanyTarget,
    fetch_company_targets,
    give_up_gone_companies,
    record_company_failure,
    save_company,
)
from crawl.react_stream import DetailParseError
from crawl.wanted_collector import (
    COMPANY_INTERVAL_MS,
    CollectBlockedError,
    DetailUnavailableError,
    collect_companies,
)
from crawl.wanted_company_parser import parse_wanted_company
from crawl.wanted_list_parser import WANTED_BASE_URL

logger = logging.getLogger("crawl.company_runner")

# 회사 한 곳의 값이 예상과 다를 때 나는 예외. DB 연결 오류는 회사 단계를 멈춰야 해서 제외
_BROKEN_COMPANY_ERRORS = (
    DetailParseError,
    psycopg.DataError,
    AttributeError,
    TypeError,
    LookupError,
    ValueError,
    RecursionError,
)
# 이보다 많이 실패한 회사는 12시간마다 다시 읽음. 그때마다 장애를 새로 알리지 않기 위한 기준
MAX_ALERT_ATTEMPTS = 3


@dataclass
class CompanyResult:
    saved: int = 0
    failed: int = 0
    # 이미 장애로 알린 회사의 반복 실패
    failed_again: int = 0
    # 사라진 페이지(404·410). 회사 하나가 내려간 것은 장애가 아니라 실패와 따로 셈
    gone: int = 0
    failures: Dict[str, int] = field(default_factory=dict)
    # 화면에 쓰는 항목이 사라진 회사 수
    missing_keys: Dict[str, int] = field(default_factory=dict)
    # 회사 단계 전체를 멈춘 예외. DSN 비밀번호가 메시지에 실릴 수 있어 종류만 저장
    error_type: Optional[str] = None

    def metrics(self) -> Dict[str, Any]:
        return dict(vars(self))


class _CompanyVisitor:
    """한 회차의 회사 페이지 결과를 저장하고 센다."""

    def __init__(
        self, dsn: str, targets: Dict[str, CompanyTarget], result: CompanyResult
    ):
        self._dsn = dsn
        self._targets = targets
        self._result = result
        # 아직 결과가 안 나온 회사. 차단되면 맨 앞을 읽던 회사로 봄(앞 페이지의 늦은 403 이면 다음 회사일 수 있음)
        self._waiting = list(targets.values())
        self.gone_ids: List[str] = []

    def on_html(self, url: str, html: str) -> None:
        target = self._targets[url]
        try:
            company = parse_wanted_company(html, int(target.external_id))
            # 공고 없이 등록한 회사는 이름을 페이지에서 얻음
            named = target._replace(name=target.name or company.name)
            save_company(self._dsn, named, company.payload)
        except _BROKEN_COMPANY_ERRORS as exc:
            self.on_failure(url, exc)
            return
        self._waiting.remove(target)
        self._result.saved += 1
        for key in company.missing_keys:
            _count(self._result.missing_keys, key)

    def on_failure(self, url: str, exc: Exception) -> None:
        target = self._targets[url]
        self._waiting.remove(target)
        logger.warning("[CRAWL_COMPANY_FAILED]", exc_info=exc, extra={"url": url})
        gone = isinstance(exc, DetailUnavailableError) and exc.gone
        attempts = self._record(target, exc, gone)
        if gone:
            self.gone_ids.append(target.external_id)
            self._result.gone += 1
            return
        _count(self._result.failures, type(exc).__name__)
        if attempts > MAX_ALERT_ATTEMPTS:
            self._result.failed_again += 1
        else:
            self._result.failed += 1

    def on_blocked(self, exc: CollectBlockedError) -> None:
        """늘 막히는 회사 한 곳이 다음 회차에도 맨 앞에서 나머지를 막지 않게 뒤로 미룬다."""
        if not self._waiting:
            return
        try:
            self._record(self._waiting[0], exc, gone=False)
        except psycopg.Error as db_error:
            # 여기서 던지면 차단이 가려짐. DSN 비밀번호가 메시지에 실릴 수 있어 종류만 기록
            logger.error(
                "[CRAWL_COMPANY_RECORD_FAILED]",
                extra={"error_type": type(db_error).__name__},
            )

    def _record(self, target: CompanyTarget, exc: Exception, gone: bool) -> int:
        return record_company_failure(
            self._dsn, target, f"{type(exc).__name__}: {exc}", gone=gone
        )


def run_companies(dsn: str, limit: int, result: CompanyResult) -> None:
    """
    아직 모으지 않은 회사를 최대 limit 곳 읽는다. 이미 모은 회사는 열지 않는다.

    도중에 차단돼 예외로 끝나도 그때까지의 결과가 result 에 남는다.
    """
    targets = {
        f"{WANTED_BASE_URL}/company/{target.external_id}": target
        for target in fetch_company_targets(dsn, limit)
    }
    if not targets:
        return
    visitor = _CompanyVisitor(dsn, targets, result)
    # 직전에 읽은 공고와의 간격
    time.sleep(COMPANY_INTERVAL_MS // 1000)
    try:
        collect_companies(list(targets), visitor.on_html, visitor.on_failure)
    except CollectBlockedError as exc:
        visitor.on_blocked(exc)
        raise
    # 다른 회사가 읽혀야 404 를 믿을 수 있음. 주소가 바뀐 회차에 포기하면 회사를 모두 잃음
    if visitor.gone_ids and result.saved:
        give_up_gone_companies(dsn, visitor.gone_ids)
    logger.info("[CRAWL_COMPANY_DONE]", extra=result.metrics())


def _count(counts: Dict[str, int], key: str) -> None:
    counts[key] = counts.get(key, 0) + 1
