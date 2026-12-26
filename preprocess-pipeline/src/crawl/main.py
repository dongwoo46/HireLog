# src/crawl/main.py
#
# 원티드 새 공고를 수집해 상세 원본을 crawl_candidate 에 넣는다.
# 실행 주기: 매시간(KST). 목록은 4시간마다 읽음.
# 실행: python -m crawl.main
#
# 환경변수:
#   CRAWL_DB_DSN         선택. 비우면 API 가 쓰는 DB_URL, DB_USERNAME, DB_PASSWORD 를 씀
#   CRAWL_MAX_SCROLLS    선택. 기본 10 (스크롤 1회당 약 40건)
#   CRAWL_MAX_DETAILS    선택. 기본 40 (한 회차에 여는 상세 페이지 수)
#
# 종료 코드: 0 성공 · 2 설정 오류 · 3 원티드 차단 · 1 그 밖의 실패
#
# 주의: DB 접속 오류는 예외 메시지에 DSN(비밀번호 포함)이 실릴 수 있어
#       메시지와 스택을 로그에 남기지 않고 예외 종류만 남긴다.

import logging
import os
import sys
import time
from dataclasses import dataclass
from typing import Any, Dict, List, Optional, Set, Tuple

import psycopg
from playwright.sync_api import Error as PlaywrightError

from crawl.candidate_repository import (
    fetch_initialized_lists,
    fetch_known_urls,
    fetch_known_urls_until,
    insert_candidates,
)
from crawl.company_runner import run_companies
from crawl.database import read_dsn
from crawl.detail_runner import run_details
from crawl.list_pages import ListEnd
from crawl.recheck_runner import run_rechecks
from crawl.run_report import LOAD_FAILED, RunReport, RunStatus, judge
from crawl.run_repository import (
    StartedRun,
    fetch_history,
    finish_run,
    start_run,
    unread_after,
)
from crawl.wanted_collector import (
    LIST_URLS,
    CollectBlockedError,
    CollectNoCardsError,
    collect_wanted_list_html,
)
from crawl.wanted_list_parser import CrawlCandidate, parse_wanted_list
from domain.job_platform import JobPlatform

logger = logging.getLogger("crawl.main")

LIST_INTERVAL_SECONDS = 30
DEFAULT_MAX_SCROLLS = 10
MAX_SCROLLS_LIMIT = 20
# 덜 읽은 구간을 다시 읽을 때의 상한(약 4,000건). 같은 상한이면 매번 같은 자리에서 멈춤
RECOVERY_MAX_SCROLLS = 100
DEFAULT_MAX_DETAILS = 40
MAX_DETAILS_LIMIT = 300
# 회사 페이지는 한 회차에 조금씩만. 하루 최대 240곳(사용자 결정 2026-12-27)
MAX_COMPANIES = 10
# 저장한 공고의 재확인. 한 주 최대 1,680건(사용자 결정 2026-12-27)
MAX_RECHECKS = 10

EXIT_OK = 0
EXIT_FAILED = 1
EXIT_CONFIG = 2
EXIT_BLOCKED = 3


def _log_error_type(event: str, error: Exception) -> None:
    """DSN 비밀번호가 메시지에 실릴 수 있는 예외는 종류만 기록한다."""
    logger.error(event, extra={"error_type": type(error).__name__})


@dataclass(frozen=True)
class _Settings:
    dsn: str
    max_scrolls: int
    max_details: int


def _read_int(name: str, default: int, limit: int) -> int:
    value = int(os.environ.get(name, str(default)))
    if not 1 <= value <= limit:
        raise ValueError(f"{name} must be in 1..{limit}: {value}")
    return value


def _read_settings() -> Optional[_Settings]:
    try:
        dsn = read_dsn()
    except ValueError as exc:
        _log_error_type(
            "[CRAWL_CONFIG_ERROR] DB_URL, DB_USERNAME or DB_PASSWORD is invalid", exc
        )
        return None
    if not dsn:
        logger.error("[CRAWL_CONFIG_ERROR] CRAWL_DB_DSN or DB_URL is required")
        return None

    try:
        return _Settings(
            dsn=dsn,
            max_scrolls=_read_int(
                "CRAWL_MAX_SCROLLS", DEFAULT_MAX_SCROLLS, MAX_SCROLLS_LIMIT
            ),
            max_details=_read_int(
                "CRAWL_MAX_DETAILS", DEFAULT_MAX_DETAILS, MAX_DETAILS_LIMIT
            ),
        )
    except ValueError as exc:
        logger.error("[CRAWL_CONFIG_ERROR] invalid number setting", exc_info=exc)
        return None


@dataclass(frozen=True)
class _ListPlan:
    source_list: str
    baseline: bool
    known_urls: Set[str]
    # 이전 회차가 덜 읽은 구간의 시작 번호
    unread_after: Optional[int] = None

    def is_incomplete(self, end: ListEnd) -> bool:
        # 기준선은 상한까지만 읽어도 됨. 그 뒤는 더 오래된 공고
        return end is ListEnd.STALLED or (
            end is ListEnd.SCROLL_CAP and not self.baseline
        )


def _plan_list(
    settings: _Settings,
    source_list: str,
    initialized: Set[str],
    known_urls: Set[str],
    history: List[Dict[str, Any]],
) -> _ListPlan:
    if source_list not in initialized:
        # 기준선이 아는 공고에서 일찍 멈추면 남은 옛 공고가 다음 회차에 새 공고로 보임
        return _ListPlan(source_list, baseline=True, known_urls=set())
    start = unread_after(history, source_list)
    if start is not None:
        known_urls = fetch_known_urls_until(
            settings.dsn, JobPlatform.WANTED.value, start
        )
    return _ListPlan(source_list, False, known_urls, start)


def _read_list(
    settings: _Settings, plan: _ListPlan
) -> Tuple[List[CrawlCandidate], int, ListEnd]:
    recovering = plan.unread_after is not None
    page = collect_wanted_list_html(
        list_url=LIST_URLS[plan.source_list],
        max_scrolls=RECOVERY_MAX_SCROLLS if recovering else settings.max_scrolls,
        known_urls=plan.known_urls,
    )
    candidates, skipped = parse_wanted_list(page.html)
    logger.info(
        "[CRAWL_WANTED_PARSED]",
        extra={
            "source_list": plan.source_list,
            "candidates": len(candidates),
            "skipped": skipped,
            "end": page.end.value,
        },
    )
    return candidates, skipped, page.end


def _collect_list(
    settings: _Settings, plan: _ListPlan, last_candidate_id: int, report: RunReport
) -> None:
    name = plan.source_list
    candidates, skipped, end = _read_list(settings, plan)
    if not candidates:
        report.add_list(name, 0, skipped, plan.unread_after)
        raise CollectNoCardsError("no candidate parsed")

    report.listed_urls.update(candidate.url for candidate in candidates)
    if not plan.is_incomplete(end):
        insert_candidates(settings.dsn, candidates, name, plan.baseline)
        report.add_list(name, len(candidates), skipped)
        return

    report.add_incomplete_list(name, end.value)
    if plan.baseline:
        # 일부만 저장하면 나머지 옛 공고가 다음 회차에 새 공고로 보임
        report.add_list(name, len(candidates), skipped)
        return
    insert_candidates(settings.dsn, candidates, name, baseline=False)
    # 저장 전에 적으면 저장이 실패한 회차가 빈 구간을 채운 것으로 남음
    first_unread = _first_unread(plan, last_candidate_id)
    report.add_list(name, len(candidates), skipped, first_unread)


def _first_unread(plan: _ListPlan, last_candidate_id: int) -> int:
    return last_candidate_id if plan.unread_after is None else plan.unread_after


def _record_load_failure(
    plan: _ListPlan, last_candidate_id: int, report: RunReport
) -> None:
    name = plan.source_list
    report.add_incomplete_list(name, LOAD_FAILED)
    # 기록이 없으면 같은 회차에 다른 목록이 저장한 공고에서 다음 회차가 일찍 멈춤
    if not plan.baseline:
        report.add_list(name, 0, 0, _first_unread(plan, last_candidate_id))


def _collect_lists(settings: _Settings, run: StartedRun, report: RunReport) -> None:
    # 원티드를 열기 전 DB 연결 확인. 연결이 틀리면 수집만 낭비
    known_urls = fetch_known_urls(settings.dsn, JobPlatform.WANTED.value)
    initialized = fetch_initialized_lists(settings.dsn)
    history = fetch_history(settings.dsn, run.run_id)
    logger.info("[CRAWL_KNOWN_URLS_LOADED]", extra={"count": len(known_urls)})

    for index, source_list in enumerate(LIST_URLS):
        if index:
            time.sleep(LIST_INTERVAL_SECONDS)
        plan = _plan_list(settings, source_list, initialized, known_urls, history)
        try:
            _collect_list(settings, plan, run.last_candidate_id, report)
        except CollectNoCardsError as exc:
            logger.error(
                "[CRAWL_WANTED_EMPTY] no job card, selectors may be stale",
                exc_info=exc,
                extra={"source_list": source_list},
            )
            report.add_empty_list(source_list)
        except PlaywrightError:
            logger.error(
                "[CRAWL_WANTED_LIST_LOAD_FAILED]",
                exc_info=True,
                extra={"source_list": source_list},
            )
            _record_load_failure(plan, run.last_candidate_id, report)
    report.lists_done = True


def _collect_companies(settings: _Settings, report: RunReport) -> None:
    """회사 읽기가 멈춰도 이미 저장한 공고 회차는 성공. 차단만 회차 전체를 멈춘다."""
    try:
        run_companies(settings.dsn, MAX_COMPANIES, report.companies)
    except CollectBlockedError:
        raise
    except Exception as exc:
        # DSN 비밀번호가 메시지에 실릴 수 있어 종류만 기록. 관리자에게는 COMPANY_FAILED 로 알림
        report.companies.error_type = type(exc).__name__
        _log_error_type("[CRAWL_COMPANIES_FAILED]", exc)


def _collect_rechecks(settings: _Settings, report: RunReport) -> None:
    """재확인이 DB·브라우저 오류로 멈춰도 새 공고 회차는 성공. 차단은 회차 전체를 멈춘다."""
    try:
        other_read = report.details.parsed > 0
        run_rechecks(settings.dsn, MAX_RECHECKS, other_read, report.rechecks)
    except (psycopg.Error, PlaywrightError) as exc:
        # 관리자에게는 RECHECK_FAILED 로 알림
        report.rechecks.error_type = type(exc).__name__
        _log_error_type("[CRAWL_RECHECKS_FAILED]", exc)


def _collect(
    settings: _Settings, run: StartedRun, report: RunReport, read_lists: bool
) -> int:
    try:
        if read_lists:
            _collect_lists(settings, run, report)
        run_details(
            settings.dsn,
            settings.max_details,
            report.listed_urls if read_lists else None,
            report.details,
        )
        _collect_companies(settings, report)
        _collect_rechecks(settings, report)
    except CollectBlockedError as exc:
        # 차단은 우회하지 않고 이번 회차 종료
        logger.error("[CRAWL_WANTED_BLOCKED]", exc_info=exc)
        report.status = RunStatus.BLOCKED
        report.block_reason = str(exc)
        return EXIT_BLOCKED
    except Exception as exc:
        # DSN 비밀번호가 메시지에 실릴 수 있어 종류만 기록
        report.error_type = type(exc).__name__
        _log_error_type("[CRAWL_FAILED]", exc)
        return EXIT_FAILED
    if report.empty_lists or report.incomplete_lists or report.details.all_failed:
        return EXIT_FAILED
    report.status = RunStatus.SUCCEEDED
    return EXIT_OK


def run(read_lists: bool = True) -> int:
    """read_lists 가 False 면 목록을 열지 않고 남은 공고의 본문만 읽는다."""
    settings = _read_settings()
    if settings is None:
        return EXIT_CONFIG

    report = RunReport()
    try:
        # 원티드를 열기 전에 기록부터. DB 가 안 되면 수집해도 저장할 수 없음
        started = start_run(settings.dsn)
        report.interrupted = started.interrupted
        exit_code = _collect(settings, started, report, read_lists)
        finish_run(
            settings.dsn,
            started.run_id,
            report.status,
            report.metrics(),
            judge(report),
        )
    except Exception as exc:
        # DB 에 못 남긴 실패는 Spring 의 «14시간 넘게 수집 없음» 이 알림
        _log_error_type("[CRAWL_RECORD_FAILED]", exc)
        return EXIT_FAILED
    return exit_code


if __name__ == "__main__":
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )
    sys.exit(run())
