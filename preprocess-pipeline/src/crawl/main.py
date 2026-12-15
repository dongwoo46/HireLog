# src/crawl/main.py
#
# 원티드 공고 URL 후보를 수집해 crawl_candidate 에 넣는다.
# 실행 주기: 매일 06:00, 18:00 (KST) 하루 두 번.
# 실행: python -m crawl.main
#
# 환경변수:
#   CRAWL_DB_DSN         필수. 예) postgresql://user:pass@host:5432/hirelog
#   CRAWL_MAX_SCROLLS    선택. 기본 5 (스크롤 1회당 약 40건)
#
# 종료 코드: 0 성공 · 2 설정 오류 · 3 원티드 차단 · 1 그 밖의 실패

import logging
import os
import sys

from crawl.candidate_repository import fetch_known_urls, insert_candidates
from crawl.wanted_collector import (
    CollectBlockedError,
    CollectNoCardsError,
    collect_wanted_list_html,
)
from crawl.wanted_list_parser import parse_wanted_list

logger = logging.getLogger("crawl.main")

DEFAULT_MAX_SCROLLS = 5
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


def run() -> int:
    dsn = os.environ.get("CRAWL_DB_DSN", "").strip()
    if not dsn:
        logger.error("[CRAWL_CONFIG_ERROR] CRAWL_DB_DSN is required")
        return EXIT_CONFIG

    try:
        max_scrolls = _read_max_scrolls()
    except ValueError as exc:
        logger.error("[CRAWL_CONFIG_ERROR] invalid CRAWL_MAX_SCROLLS", exc_info=exc)
        return EXIT_CONFIG

    # 원티드를 열기 전에 DB 연결부터 확인한다. 연결이 틀렸으면 수집만 낭비하게 된다
    try:
        known_urls = fetch_known_urls(dsn)
    except Exception:
        logger.exception("[CRAWL_DB_ERROR] cannot read known urls")
        return EXIT_FAILED
    logger.info("[CRAWL_KNOWN_URLS_LOADED]", extra={"count": len(known_urls)})

    try:
        html = collect_wanted_list_html(max_scrolls=max_scrolls, known_urls=known_urls)
    except CollectBlockedError as exc:
        # 차단은 우회하지 않고 오늘 수집을 끝낸다
        logger.error("[CRAWL_WANTED_BLOCKED]", exc_info=exc)
        return EXIT_BLOCKED
    except CollectNoCardsError as exc:
        logger.error(
            "[CRAWL_WANTED_EMPTY] no job card appeared, selectors may be stale",
            exc_info=exc,
        )
        return EXIT_FAILED

    candidates, skipped = parse_wanted_list(html)
    logger.info(
        "[CRAWL_WANTED_PARSED]",
        extra={"candidates": len(candidates), "skipped": skipped},
    )

    if not candidates:
        # 카드가 하나도 없으면 성공이 아니라 구조 변경 의심이다
        logger.error("[CRAWL_WANTED_EMPTY] no candidate parsed — selectors may be stale")
        return EXIT_FAILED

    insert_candidates(dsn, candidates)
    return EXIT_OK


if __name__ == "__main__":
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )
    sys.exit(run())
