# src/crawl/wanted_collector.py

import logging
from typing import AbstractSet, List
from urllib.parse import urlparse

from playwright.sync_api import TimeoutError as PlaywrightTimeoutError
from playwright.sync_api import sync_playwright

from crawl.wanted_list_parser import is_caught_up

logger = logging.getLogger(__name__)

# 원티드 직군 id: 개발 (목록 페이지 __NEXT_DATA__ 의 tags.category 에서 확인)
DEVELOPER_CATEGORY_ID = 518
# 정렬 키도 같은 데이터(filterData.job_sort)에서 확인한 값. 기본 정렬에 기대지 않고 명시한다
LATEST_ORDER = "job.latest_order"
# 경력 범위: 신입(0) ~ 3년. years 를 두 번 주면 범위로 적용된다
# (실측: 필터 없음 100건 중 37건이 최소 경력 3년 초과, 적용 후 60건 중 0건)
YEARS_FROM = 0
YEARS_TO = 3
LIST_URL = (
    f"https://www.wanted.co.kr/wdlist/{DEVELOPER_CATEGORY_ID}"
    f"?job_sort={LATEST_ORDER}&years={YEARS_FROM}&years={YEARS_TO}"
)
CARD_SELECTOR = 'a[href^="/wd/"]'

# 정직한 식별자 — 브라우저로 위장하지 않는다
USER_AGENT = "HireLogBot/0.1 (personal job archive; twice daily)"

# 차단 신호. 받으면 우회 없이 즉시 중단한다
BLOCK_STATUSES = (403, 429)

NAVIGATION_TIMEOUT_MS = 30_000
FIRST_CARD_TIMEOUT_MS = 15_000


class CollectBlockedError(Exception):
    """원티드가 차단 응답(403/429)을 준 경우. 재시도·우회하지 않는다."""


class CollectNoCardsError(Exception):
    """차단 신호 없이 공고 카드가 나타나지 않은 경우. 페이지 구조 변경을 의심한다."""


def is_wanted_host(url: str) -> bool:
    """호스트가 wanted.co.kr 이거나 그 하위 도메인인지. 부분 문자열 비교는 하지 않는다."""
    hostname = urlparse(url).hostname or ""
    return hostname == "wanted.co.kr" or hostname.endswith(".wanted.co.kr")


def is_block_response(url: str, status: int) -> bool:
    return status in BLOCK_STATUSES and is_wanted_host(url)


def collect_wanted_list_html(
    max_scrolls: int,
    scroll_wait_ms: int = 2_000,
    list_url: str = LIST_URL,
    known_urls: AbstractSet[str] = frozenset(),
) -> str:
    """
    원티드 목록 페이지를 헤드리스 브라우저로 렌더링해 HTML 을 반환한다.

    정책:
    - 페이지가 스스로 불러오는 요청만 발생한다 (/api/ 직접 호출 없음)
    - 목록 URL 1개만 연다
    - 403/429 는 페이지 이동뿐 아니라 하위 요청 응답에서도 감지해 중단한다
    - 스크롤로 카드 수가 늘지 않거나, 새로 불러온 카드가 전부 known_urls 에 있으면 멈춘다
      (최신순 목록이라 그 뒤는 이미 본 공고다)
    - max_scrolls 는 한 번에 가져올 상한이다
    """
    blocked_urls: List[str] = []

    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True)
        try:
            page = _open_list_page(browser, list_url, blocked_urls)
            _scroll_until_done(
                page, blocked_urls, max_scrolls, scroll_wait_ms, known_urls
            )
            _raise_if_blocked(blocked_urls)
            return page.content()
        finally:
            browser.close()


def _open_list_page(browser, list_url: str, blocked_urls: List[str]):
    context = browser.new_context(user_agent=USER_AGENT, locale="ko-KR")
    page = context.new_page()
    page.on(
        "response",
        lambda response: blocked_urls.append(response.url)
        if is_block_response(response.url, response.status)
        else None,
    )

    response = page.goto(
        list_url, wait_until="domcontentloaded", timeout=NAVIGATION_TIMEOUT_MS
    )
    if response is None or response.status in BLOCK_STATUSES:
        raise CollectBlockedError(
            f"list page blocked: status={getattr(response, 'status', None)}"
        )

    try:
        page.wait_for_selector(CARD_SELECTOR, timeout=FIRST_CARD_TIMEOUT_MS)
    except PlaywrightTimeoutError as exc:
        # 하위 요청이 차단돼 카드가 안 뜬 경우는 구조 변경이 아니라 차단이다
        _raise_if_blocked(blocked_urls, cause=exc)
        raise CollectNoCardsError("no job card appeared") from exc

    return page


def _scroll_until_done(
    page,
    blocked_urls: List[str],
    max_scrolls: int,
    scroll_wait_ms: int,
    known_urls: AbstractSet[str],
) -> None:
    hrefs = _card_hrefs(page)

    for scroll_index in range(max_scrolls):
        _raise_if_blocked(blocked_urls)

        page.evaluate("window.scrollTo(0, document.body.scrollHeight)")
        page.wait_for_timeout(scroll_wait_ms)

        current = _card_hrefs(page)
        new_hrefs = current[len(hrefs):]
        logger.info(
            "[CRAWL_WANTED_SCROLL]",
            extra={"index": scroll_index + 1, "cards": len(current)},
        )

        if not new_hrefs:
            return
        hrefs = current

        # 첫 화면만으로는 멈추지 않는다. 스크롤로 불러온 배치가 전부 아는 공고일 때만 멈춘다
        if is_caught_up(new_hrefs, known_urls):
            logger.info(
                "[CRAWL_WANTED_CAUGHT_UP]",
                extra={"index": scroll_index + 1, "cards": len(current)},
            )
            return


def _card_hrefs(page) -> List[str]:
    return page.eval_on_selector_all(
        CARD_SELECTOR, "elements => elements.map(e => e.getAttribute('href'))"
    )


def _raise_if_blocked(blocked_urls: List[str], cause=None) -> None:
    if blocked_urls:
        raise CollectBlockedError(f"blocked response: {blocked_urls[0]}") from cause
