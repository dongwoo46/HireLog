# src/crawl/company_runner.py
#
# 공고를 낸 회사의 원티드 페이지를 회차마다 조금씩 읽어 저장

import logging
import time
from dataclasses import dataclass, field
from typing import Any, Dict, List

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
    DetailUnavailableError,
    collect_companies,
)
from crawl.wanted_company_parser import parse_wanted_company
from crawl.wanted_list_parser import WANTED_BASE_URL

logger = logging.getLogger("crawl.company_runner")

# 회사 한 곳의 값이 예상과 다를 때 나는 예외. DB 연결 오류는 회차 전체를 멈춰야 해서 제외
_BROKEN_COMPANY_ERRORS = (
    DetailParseError,
    psycopg.DataError,
    AttributeError,
    TypeError,
    LookupError,
    ValueError,
    RecursionError,
)


@dataclass
class CompanyResult:
    saved: int = 0
    failed: int = 0
    # 사라진 페이지(404·410). 장애가 아니라 실패와 따로 셈
    gone: int = 0
    failures: Dict[str, int] = field(default_factory=dict)
    # 화면에 쓰는 항목이 사라진 회사 수
    missing_keys: Dict[str, int] = field(default_factory=dict)

    def metrics(self) -> Dict[str, Any]:
        return dict(vars(self))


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
    gone_ids: List[str] = []

    def on_failure(url: str, exc: Exception) -> None:
        target = targets[url]
        gone = isinstance(exc, DetailUnavailableError) and exc.gone
        if gone:
            gone_ids.append(target.external_id)
            result.gone += 1
        else:
            _count(result.failures, type(exc).__name__)
            result.failed += 1
        logger.warning("[CRAWL_COMPANY_FAILED]", exc_info=exc, extra={"url": url})
        record_company_failure(dsn, target, f"{type(exc).__name__}: {exc}", gone=gone)

    def on_html(url: str, html: str) -> None:
        try:
            _store(dsn, targets[url], html, result)
        except _BROKEN_COMPANY_ERRORS as exc:
            on_failure(url, exc)

    # 직전에 읽은 공고와의 간격
    time.sleep(COMPANY_INTERVAL_MS // 1000)
    collect_companies(list(targets), on_html, on_failure)
    # 다른 회사가 읽혀야 404 를 믿을 수 있음. 주소가 바뀐 회차에 포기하면 회사를 모두 잃음
    if gone_ids and result.saved:
        give_up_gone_companies(dsn, gone_ids)
    logger.info("[CRAWL_COMPANY_DONE]", extra=result.metrics())


def _store(dsn: str, target: CompanyTarget, html: str, result: CompanyResult) -> None:
    company = parse_wanted_company(html, int(target.external_id))
    save_company(dsn, target, company.payload)
    result.saved += 1
    for key in company.missing_keys:
        _count(result.missing_keys, key)


def _count(counts: Dict[str, int], key: str) -> None:
    counts[key] = counts.get(key, 0) + 1
