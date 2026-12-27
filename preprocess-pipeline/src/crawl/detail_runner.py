# src/crawl/detail_runner.py

import logging
import re
from dataclasses import dataclass, field
from typing import AbstractSet, Any, Dict, List, Optional, Set

import psycopg

from crawl.candidate_repository import (
    exclude_candidate,
    fetch_detail_targets,
    give_up_gone,
    record_detail_failure,
    save_detail,
)
from crawl.company_repository import fetch_excluded_companies
from crawl.tech_stack import extract_tech_stack
from crawl.wanted_collector import DetailUnavailableError, collect_details
from crawl.wanted_detail_parser import (
    DetailParseError,
    WantedDetail,
    parse_wanted_detail,
)
from crawl.wanted_filter import FilterReason, first_filter

logger = logging.getLogger("crawl.detail_runner")

_JOB_ID = re.compile(r"/wd/([0-9]+)$")
# 공고 한 건의 값이 예상과 다를 때 나는 예외. DB 연결 오류는 회차 전체를 멈춰야 해서 제외
BROKEN_POSTING_ERRORS = (
    DetailParseError,
    psycopg.DataError,
    AttributeError,
    TypeError,
    LookupError,
    ValueError,
    RecursionError,
)


@dataclass
class DetailResult:
    saved: int = 0
    excluded: int = 0
    failed: int = 0
    # 내려간 공고(404·410). 장애가 아니라 실패와 따로 셈
    gone: int = 0
    # 그중 이번 회차 목록에 있던 공고. 내려간 게 아니라 상세 주소가 바뀐 신호
    gone_listed: int = 0
    without_career: int = 0
    without_location: int = 0
    without_skill_tags: int = 0
    # 실패 예외 종류별 건수
    failures: Dict[str, int] = field(default_factory=dict)
    added_keys: Set[str] = field(default_factory=set)
    removed_keys: Set[str] = field(default_factory=set)

    @property
    def parsed(self) -> int:
        return self.saved + self.excluded

    def metrics(self) -> Dict[str, Any]:
        return {
            **vars(self),
            "added_keys": sorted(self.added_keys),
            "removed_keys": sorted(self.removed_keys),
        }

    @property
    def all_failed(self) -> bool:
        return self.parsed == 0 and (self.failed > 0 or self.gone_listed > 0)

    @property
    def gone_suspicious(self) -> bool:
        return self.gone_listed > 0 and self.gone_listed >= self.parsed


def run_details(
    dsn: str,
    limit: int,
    listed_urls: Optional[AbstractSet[str]],
    result: DetailResult,
) -> None:
    """
    상세가 없는 새 공고를 열어 원본을 저장하거나 1차 필터로 제외한다.

    listed_urls 는 이번 회차 목록에 있던 공고다. 목록을 안 읽은 회차는 None 이고,
    404 가 내려간 것인지 주소가 바뀐 것인지 몰라 포기하지 않는다.

    도중에 차단돼 예외로 끝나도 그때까지의 결과가 result 에 남는다.
    """
    gone_urls: List[str] = []
    excluded_companies = fetch_excluded_companies(dsn)

    def on_failure(url: str, exc: Exception) -> None:
        gone = _is_gone(exc)
        if gone:
            gone_urls.append(url)
            result.gone += 1
            result.gone_listed += url in (listed_urls or ())
        else:
            _count_failure(result, exc)
        logger.warning("[CRAWL_DETAIL_FAILED]", exc_info=exc, extra={"url": url})
        record_detail_failure(dsn, url, f"{type(exc).__name__}: {exc}", gone=gone)

    def on_html(url: str, html: str) -> None:
        try:
            _store(dsn, url, html, excluded_companies, result)
        except BROKEN_POSTING_ERRORS as exc:
            on_failure(url, exc)

    collect_details(fetch_detail_targets(dsn, limit), on_html, on_failure)
    # 다른 공고가 읽혀야 404 를 믿을 수 있음. 주소가 바뀐 회차에 포기하면 새 공고를 모두 잃음
    can_judge_gone = listed_urls is not None and result.parsed > 0
    if gone_urls and can_judge_gone and not result.gone_suspicious:
        give_up_gone(dsn, gone_urls)
    logger.info("[CRAWL_DETAIL_DONE]", extra=result.metrics())


def _is_gone(exc: Exception) -> bool:
    return isinstance(exc, DetailUnavailableError) and exc.gone


def _count_failure(result: DetailResult, exc: Exception) -> None:
    result.failed += 1
    name = type(exc).__name__
    result.failures[name] = result.failures.get(name, 0) + 1


def _count_fields(result: DetailResult, detail: WantedDetail) -> None:
    result.added_keys.update(detail.added_keys)
    result.removed_keys.update(detail.removed_keys)
    result.without_career += not detail.payload.get("career")
    result.without_location += not (detail.payload.get("address") or {}).get("location")
    result.without_skill_tags += not detail.skill_tags


def _filter_reason(
    payload: Dict[str, Any], excluded_companies: AbstractSet[str]
) -> Optional[FilterReason]:
    company_id = (payload.get("company") or {}).get("company_id")
    if str(company_id) in excluded_companies:
        return FilterReason.EXCLUDED_COMPANY
    return first_filter(payload)


def _store(
    dsn: str,
    url: str,
    html: str,
    excluded_companies: AbstractSet[str],
    result: DetailResult,
) -> None:
    detail = parse_wanted_detail(html, job_id_of(url))
    _warn_if_changed(detail)
    reason = _filter_reason(detail.payload, excluded_companies)
    if reason:
        exclude_candidate(dsn, url, reason.value)
        result.excluded += 1
    else:
        save_detail(dsn, url, to_record(detail))
        result.saved += 1
    _count_fields(result, detail)


def to_record(detail: WantedDetail) -> Dict[str, Any]:
    return {
        "payload": detail.payload,
        "skill_tags": list(detail.skill_tags),
        "company_tags": list(detail.company_tags),
        "tech_stack": extract_tech_stack(detail.payload, detail.skill_tags),
    }


def job_id_of(url: str) -> int:
    match = _JOB_ID.search(url)
    if match is None:
        raise DetailParseError(f"not a job url: {url}")
    return int(match.group(1))


def _warn_if_changed(detail: WantedDetail) -> None:
    if detail.added_keys or detail.removed_keys:
        logger.warning(
            "[CRAWL_DETAIL_SCHEMA_CHANGED]",
            extra={
                "url": detail.url,
                "added": detail.added_keys,
                "removed": detail.removed_keys,
            },
        )
