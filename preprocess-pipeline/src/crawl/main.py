# src/crawl/main.py
#
# 원티드 새 공고를 수집해 상세 원본을 crawl_candidate 에 넣는다.
# 실행 주기: 매일 06:00, 18:00 (KST) 하루 두 번.
# 실행: python -m crawl.main
#
# 환경변수:
#   CRAWL_DB_DSN         필수. 예) postgresql://user:pass@host:5432/hirelog
#   CRAWL_MAX_SCROLLS    선택. 기본 10 (스크롤 1회당 약 40건)
#   CRAWL_MAX_DETAILS    선택. 기본 100 (한 회차에 여는 상세 페이지 수)
#
# 종료 코드: 0 성공 · 2 설정 오류 · 3 원티드 차단 · 1 그 밖의 실패
#
# 주의: DB 접속 오류는 예외 메시지에 DSN(비밀번호 포함)이 실릴 수 있어
#       메시지와 스택을 로그에 남기지 않고 예외 종류만 남긴다.

import logging
import os
import sys
from dataclasses import dataclass
from typing import Optional, Set

from crawl.candidate_repository import (
    fetch_initialized_lists,
    fetch_known_urls,
    insert_candidates,
)
from crawl.detail_runner import run_details
from crawl.run_report import RunReport, RunStatus, judge
from crawl.run_repository import finish_run, start_run
from crawl.wanted_collector import (
    LIST_URLS,
    CollectBlockedError,
    CollectNoCardsError,
    collect_wanted_list_html,
)
from crawl.wanted_list_parser import parse_wanted_list
from domain.job_platform import JobPlatform

logger = logging.getLogger("crawl.main")

DEFAULT_MAX_SCROLLS = 10
MAX_SCROLLS_LIMIT = 20
DEFAULT_MAX_DETAILS = 100
MAX_DETAILS_LIMIT = 300

EXIT_OK = 0
EXIT_FAILED = 1
EXIT_CONFIG = 2
EXIT_BLOCKED = 3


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
    dsn = os.environ.get("CRAWL_DB_DSN", "").strip()
    if not dsn:
        logger.error("[CRAWL_CONFIG_ERROR] CRAWL_DB_DSN is required")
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


def _collect_list(
    settings: _Settings,
    source_list: str,
    known_urls: Set[str],
    baseline: bool,
    report: RunReport,
) -> None:
    # 기준선이 아는 공고에서 일찍 멈추면 남은 옛 공고가 다음 회차에 새 공고로 보임
    html = collect_wanted_list_html(
        list_url=LIST_URLS[source_list],
        max_scrolls=settings.max_scrolls,
        known_urls=set() if baseline else known_urls,
    )
    candidates, skipped = parse_wanted_list(html)
    logger.info(
        "[CRAWL_WANTED_PARSED]",
        extra={
            "source_list": source_list,
            "candidates": len(candidates),
            "skipped": skipped,
        },
    )
    report.add_list(source_list, len(candidates), skipped)
    if not candidates:
        raise CollectNoCardsError("no candidate parsed")
    insert_candidates(settings.dsn, candidates, source_list, baseline)


def _collect_lists(settings: _Settings, report: RunReport) -> None:
    # 원티드를 열기 전 DB 연결 확인. 연결이 틀리면 수집만 낭비
    known_urls = fetch_known_urls(settings.dsn, JobPlatform.WANTED.value)
    initialized = fetch_initialized_lists(settings.dsn)
    logger.info("[CRAWL_KNOWN_URLS_LOADED]", extra={"count": len(known_urls)})

    for source_list in LIST_URLS:
        try:
            _collect_list(
                settings,
                source_list,
                known_urls,
                source_list not in initialized,
                report,
            )
        except CollectNoCardsError as exc:
            logger.error(
                "[CRAWL_WANTED_EMPTY] no job card, selectors may be stale",
                exc_info=exc,
                extra={"source_list": source_list},
            )
            report.add_empty_list(source_list)
    report.lists_done = True


def _collect(settings: _Settings, report: RunReport) -> int:
    try:
        _collect_lists(settings, report)
        run_details(settings.dsn, settings.max_details, report.details)
    except CollectBlockedError as exc:
        # 차단은 우회하지 않고 이번 회차 종료
        logger.error("[CRAWL_WANTED_BLOCKED]", exc_info=exc)
        report.status = RunStatus.BLOCKED
        return EXIT_BLOCKED
    except Exception as exc:
        # DSN 비밀번호가 메시지에 실릴 수 있어 종류만 기록
        report.error_type = type(exc).__name__
        logger.error("[CRAWL_FAILED]", extra={"error_type": report.error_type})
        return EXIT_FAILED
    if report.empty_lists or report.details.all_failed:
        return EXIT_FAILED
    report.status = RunStatus.SUCCEEDED
    return EXIT_OK


def run() -> int:
    settings = _read_settings()
    if settings is None:
        return EXIT_CONFIG

    report = RunReport()
    try:
        # 원티드를 열기 전에 기록부터. DB 가 안 되면 수집해도 저장할 수 없음
        run_id, report.interrupted = start_run(settings.dsn)
        exit_code = _collect(settings, report)
        finish_run(
            settings.dsn, run_id, report.status, report.metrics(), judge(report)
        )
    except Exception as exc:
        # DB 에 못 남긴 실패는 Spring 의 «14시간 넘게 수집 없음» 이 알림
        logger.error(
            "[CRAWL_RECORD_FAILED]", extra={"error_type": type(exc).__name__}
        )
        return EXIT_FAILED
    return exit_code


if __name__ == "__main__":
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )
    sys.exit(run())
