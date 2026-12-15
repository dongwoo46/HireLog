# src/crawl/main.py
#
# 원티드 공고 URL 후보를 수집해 crawl_candidate 에 넣는다.
# 실행 주기: 매일 06:00, 18:00 (KST) 하루 두 번.
# 실행: python -m crawl.main
#
# 환경변수:
#   CRAWL_DB_DSN         필수. 예) postgresql://user:pass@host:5432/hirelog
#   CRAWL_MAX_SCROLLS    선택. 기본 10 (스크롤 1회당 약 40건)
#
# 종료 코드: 0 성공 · 2 설정 오류 · 3 원티드 차단 · 1 그 밖의 실패
#
# 주의: DB 접속 오류는 예외 메시지에 DSN(비밀번호 포함)이 실릴 수 있어
#       메시지와 스택을 로그에 남기지 않고 예외 종류만 남긴다.

import logging
import os
import sys
from typing import Optional, Set, Tuple

from crawl.candidate_repository import fetch_known_urls, insert_candidates
from crawl.wanted_collector import (
    CollectBlockedError,
    CollectNoCardsError,
    collect_wanted_list_html,
)
from crawl.wanted_list_parser import CrawlCandidate, parse_wanted_list
from domain.job_platform import JobPlatform

logger = logging.getLogger("crawl.main")

DEFAULT_MAX_SCROLLS = 10
MAX_SCROLLS_LIMIT = 20

EXIT_OK = 0
EXIT_FAILED = 1
EXIT_CONFIG = 2
EXIT_BLOCKED = 3


def _read_max_scrolls() -> int:
    raw = os.environ.get("CRAWL_MAX_SCROLLS", str(DEFAULT_MAX_SCROLLS))
    value = int(raw)
    if not 1 <= value <= MAX_SCROLLS_LIMIT:
        raise ValueError(f"CRAWL_MAX_SCROLLS must be in 1..{MAX_SCROLLS_LIMIT}: {value}")
    return value


def _read_settings() -> Optional[Tuple[str, int]]:
    dsn = os.environ.get("CRAWL_DB_DSN", "").strip()
    if not dsn:
        logger.error("[CRAWL_CONFIG_ERROR] CRAWL_DB_DSN is required")
        return None

    try:
        return dsn, _read_max_scrolls()
    except ValueError as exc:
        logger.error("[CRAWL_CONFIG_ERROR] invalid CRAWL_MAX_SCROLLS", exc_info=exc)
        return None


def _load_known_urls(dsn: str) -> Optional[Set[str]]:
    # 원티드를 열기 전에 DB 연결부터 확인한다. 연결이 틀렸으면 수집만 낭비하게 된다
    try:
        known_urls = fetch_known_urls(dsn, JobPlatform.WANTED.value)
    except Exception as exc:
        logger.error(
            "[CRAWL_DB_ERROR] cannot read known urls",
            extra={"error_type": type(exc).__name__},
        )
        return None

    logger.info("[CRAWL_KNOWN_URLS_LOADED]", extra={"count": len(known_urls)})
    return known_urls


def _collect(max_scrolls: int, known_urls: Set[str]) -> Tuple[Optional[str], int]:
    """(html, 종료 코드). html 이 None 이면 종료 코드로 끝낸다."""
    try:
        html = collect_wanted_list_html(max_scrolls=max_scrolls, known_urls=known_urls)
    except CollectBlockedError as exc:
        # 차단은 우회하지 않고 오늘 수집을 끝낸다
        logger.error("[CRAWL_WANTED_BLOCKED]", exc_info=exc)
        return None, EXIT_BLOCKED
    except CollectNoCardsError as exc:
        logger.error(
            "[CRAWL_WANTED_EMPTY] no job card appeared, selectors may be stale",
            exc_info=exc,
        )
        return None, EXIT_FAILED
    return html, EXIT_OK


def _parse(html: str) -> list[CrawlCandidate]:
    candidates, skipped = parse_wanted_list(html)
    logger.info(
        "[CRAWL_WANTED_PARSED]",
        extra={"candidates": len(candidates), "skipped": skipped},
    )
    return candidates


def _save(dsn: str, candidates: list[CrawlCandidate]) -> int:
    try:
        insert_candidates(dsn, candidates)
    except Exception as exc:
        logger.error(
            "[CRAWL_DB_ERROR] cannot save candidates",
            extra={"error_type": type(exc).__name__},
        )
        return EXIT_FAILED
    return EXIT_OK


def run() -> int:
    settings = _read_settings()
    if settings is None:
        return EXIT_CONFIG
    dsn, max_scrolls = settings

    known_urls = _load_known_urls(dsn)
    if known_urls is None:
        return EXIT_FAILED

    html, exit_code = _collect(max_scrolls, known_urls)
    if html is None:
        return exit_code

    candidates = _parse(html)
    if not candidates:
        # 카드가 하나도 없으면 성공이 아니라 구조 변경 의심이다
        logger.error("[CRAWL_WANTED_EMPTY] no candidate parsed, selectors may be stale")
        return EXIT_FAILED

    return _save(dsn, candidates)


if __name__ == "__main__":
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )
    sys.exit(run())
