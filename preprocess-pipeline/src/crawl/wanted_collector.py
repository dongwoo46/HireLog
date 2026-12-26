# src/crawl/wanted_collector.py

import logging
from typing import AbstractSet, Any, Callable, List, NamedTuple, Optional, Sequence
from urllib.parse import urlparse

from playwright.sync_api import Error as PlaywrightError
from playwright.sync_api import TimeoutError as PlaywrightTimeoutError
from playwright.sync_api import sync_playwright

from crawl.list_pages import ListEnd, ListPages
from crawl.relay_client import pick_relay
from crawl.wanted_list_parser import is_caught_up

logger = logging.getLogger(__name__)

# 원티드 직군 경로 (static.wanted.co.kr/tags?tags=category 에서 확인)
# 507(경영·비즈니스) 전체는 회계·총무가 섞여 있어 하위 직무만 쓴다
LIST_PATHS = {
    "development": "518",
    "product-owner": "507/559",
    "service-planner": "507/565",
    "data-analyst": "507/656",
    "ax-consultant": "507/10809",
}
# 정렬 키도 같은 데이터(filterData.job_sort)에서 확인한 값. 기본 정렬에 기대지 않고 명시한다
LATEST_ORDER = "job.latest_order"
# 경력 범위: 신입(0) ~ 5년. years 를 두 번 주면 범위로 적용된다
# (실측: 필터 없음 100건 중 37건이 최소 경력 3년 초과, 적용 후 60건 중 0건)
YEARS_FROM = 0
YEARS_TO = 5
# 키는 crawl_candidate.source_lists 값. 경력 범위가 바뀌면 새 목록이라 기준선 재생성
LIST_URLS = {
    f"{name}:{YEARS_FROM}-{YEARS_TO}": (
        f"https://www.wanted.co.kr/wdlist/{path}"
        f"?job_sort={LATEST_ORDER}&years={YEARS_FROM}&years={YEARS_TO}"
    )
    for name, path in LIST_PATHS.items()
}
CARD_SELECTOR = 'a[href^="/wd/"]'

# 정직한 식별자 — 브라우저로 위장하지 않는다
USER_AGENT = "HireLogBot/0.1 (personal job archive; hourly)"

# 차단 신호. 받으면 우회 없이 즉시 중단한다
BLOCK_STATUSES = (403, 429)
GONE_STATUSES = (404, 410)
# 이미지·CSS 같은 부수 리소스의 403 은 차단이 아니다(없는 로고 하나가 매 회차 오경보를 만든다)
BLOCK_RESOURCE_TYPES = frozenset({"document", "xhr", "fetch"})

NAVIGATION_TIMEOUT_MS = 30_000
FIRST_CARD_TIMEOUT_MS = 15_000
# Playwright 호출 하나가 멈춰 스케줄러 전체가 영원히 기다리는 일을 막는다
DEFAULT_ACTION_TIMEOUT_MS = 30_000

# 요청 간격. 2026-12-26 운영 첫 수집이 차단돼 늘림
SCROLL_INTERVAL_MS = 8_000
DETAIL_INTERVAL_MS = 10_000
COMPANY_INTERVAL_MS = 15_000
TAGS_TIMEOUT_MS = 15_000
TAGS_LOADED_SCRIPT = "() => !document.querySelector('[class*=\"Tags__Dimmed\"]')"

# 스크롤 뒤 카드가 안 늘어도 일시 지연일 수 있어 이 횟수만큼 더 기다려 본다
NO_GROWTH_RETRIES = 2


class CollectBlockedError(Exception):
    """원티드가 차단 응답(403/429)을 준 경우. 재시도·우회하지 않는다."""


class DetailUnavailableError(Exception):
    """상세 페이지가 정상 응답(200)이 아닌 경우."""

    def __init__(self, status: Optional[int]):
        super().__init__(f"detail page status={status}")
        self.status = status

    @property
    def gone(self) -> bool:
        """내려간 공고. 수집기 고장이 아님."""
        return self.status in GONE_STATUSES


class CollectNoCardsError(Exception):
    """차단 신호 없이 공고 카드가 나타나지 않은 경우. 페이지 구조 변경을 의심한다."""


class ListPage(NamedTuple):
    html: str
    end: ListEnd


def is_wanted_host(url: str) -> bool:
    """호스트가 wanted.co.kr 이거나 그 하위 도메인인지. 부분 문자열 비교는 하지 않는다."""
    hostname = urlparse(url).hostname or ""
    return hostname == "wanted.co.kr" or hostname.endswith(".wanted.co.kr")


def is_block_response(url: str, status: int, resource_type: str) -> bool:
    return (
        status in BLOCK_STATUSES
        and resource_type in BLOCK_RESOURCE_TYPES
        and is_wanted_host(url)
    )


def collect_wanted_list_html(
    list_url: str,
    max_scrolls: int,
    scroll_wait_ms: int = SCROLL_INTERVAL_MS,
    known_urls: AbstractSet[str] = frozenset(),
) -> ListPage:
    """
    원티드 목록 페이지를 헤드리스 브라우저로 렌더링해 HTML 과 멈춘 이유를 반환한다.

    정책:
    - 페이지가 스스로 불러오는 요청만 발생한다 (/api/ 직접 호출 없음)
    - 목록 URL 1개만 연다
    - 403/429 는 페이지 이동뿐 아니라 하위 문서·데이터 요청 응답에서도 감지해 중단한다
    - 스크롤로 새로 불러온 카드가 전부 known_urls 에 있으면 멈춘다
      (최신순 목록이라 그 뒤는 이미 본 공고다)
    - max_scrolls 는 한 번에 가져올 상한이다
    - STALLED·SCROLL_CAP 이면 아는 공고까지 읽지 못한 것이다. 빈 구간은 호출한 쪽이 다시 읽는다
    """
    blocked_urls: List[str] = []
    list_pages = ListPages()

    with sync_playwright() as playwright:
        browser = _launch(playwright)
        try:
            page = _open_list_page(browser, list_url, blocked_urls, list_pages)
            end = _scroll_until_done(
                page, blocked_urls, max_scrolls, scroll_wait_ms, known_urls, list_pages
            )
            _raise_if_blocked(blocked_urls)
            return ListPage(page.content(), end)
        except PlaywrightError as exc:
            # 호출한 쪽은 이 오류를 목록 하나의 실패로 넘김. 차단이면 전체를 멈춰야 함
            _raise_if_blocked(blocked_urls, cause=exc)
            raise
        finally:
            _close_quietly(browser)


def collect_details(
    urls: Sequence[str],
    on_html: Callable[[str, str], None],
    on_failure: Callable[[str, Exception], None],
    interval_ms: int = DETAIL_INTERVAL_MS,
) -> None:
    """
    공고 상세를 한 건씩 간격을 두고 열어 HTML 을 넘긴다.

    한 건의 실패는 on_failure 로 알리고 다음 공고로 넘어간다. 차단은 즉시 전체를 중단한다.
    """
    _collect_pages(urls, on_html, on_failure, interval_ms, _detail_html)


def collect_companies(
    urls: Sequence[str],
    on_html: Callable[[str, str], None],
    on_failure: Callable[[str, Exception], None],
) -> None:
    """회사 페이지를 공고 상세와 같은 규칙으로 읽는다. 데이터가 첫 응답에 있어 화면 로딩은 기다리지 않는다."""
    _collect_pages(urls, on_html, on_failure, COMPANY_INTERVAL_MS, _page_html)


def _collect_pages(
    urls: Sequence[str],
    on_html: Callable[[str, str], None],
    on_failure: Callable[[str, Exception], None],
    interval_ms: int,
    read_html: Callable[[Any, str], str],
) -> None:
    if not urls:
        return
    blocked_urls: List[str] = []
    with sync_playwright() as playwright:
        browser = _launch(playwright)
        try:
            page = _new_page(browser, blocked_urls)
            _visit_details(
                page, urls, blocked_urls, on_html, on_failure, interval_ms, read_html
            )
        finally:
            _close_quietly(browser)


def _visit_details(
    page,
    urls: Sequence[str],
    blocked_urls: List[str],
    on_html: Callable[[str, str], None],
    on_failure: Callable[[str, Exception], None],
    interval_ms: int,
    read_html: Callable[[Any, str], str],
) -> None:
    for index, url in enumerate(urls):
        if index:
            page.wait_for_timeout(interval_ms)
            _raise_if_blocked(blocked_urls)
        try:
            html = read_html(page, url)
        except (PlaywrightError, DetailUnavailableError) as exc:
            _raise_if_blocked(blocked_urls, cause=exc)
            logger.warning(
                "crawl_detail_failed",
                extra={"url": url, "error_type": type(exc).__name__},
            )
            on_failure(url, exc)
            continue
        _raise_if_blocked(blocked_urls)
        on_html(url, html)


def _open_page(page, url: str) -> None:
    response = page.goto(
        url, wait_until="domcontentloaded", timeout=NAVIGATION_TIMEOUT_MS
    )
    status = getattr(response, "status", None)
    if status in BLOCK_STATUSES:
        raise CollectBlockedError(f"page blocked: status={status} url={url}")
    if status != 200:
        raise DetailUnavailableError(status)


def _page_html(page, url: str) -> str:
    _open_page(page, url)
    return page.content()


def _detail_html(page, url: str) -> str:
    _open_page(page, url)
    page.evaluate("window.scrollTo(0, document.body.scrollHeight)")
    # 태그는 화면이 열린 뒤 채워짐. 로딩용 빈 칸이 사라질 때까지 대기
    page.wait_for_function(TAGS_LOADED_SCRIPT, timeout=TAGS_TIMEOUT_MS)
    return page.content()


def _launch(playwright):
    relay = pick_relay()
    return playwright.chromium.launch(
        headless=True, proxy={"server": relay} if relay else None
    )


def _new_page(browser, blocked_urls: List[str]):
    context = browser.new_context(user_agent=USER_AGENT, locale="ko-KR")
    context.set_default_timeout(DEFAULT_ACTION_TIMEOUT_MS)
    page = context.new_page()
    page.on(
        "response",
        lambda response: blocked_urls.append(f"{response.status} {response.url}")
        if is_block_response(
            response.url, response.status, response.request.resource_type
        )
        else None,
    )
    return page


def _open_list_page(
    browser, list_url: str, blocked_urls: List[str], list_pages: ListPages
):
    page = _new_page(browser, blocked_urls)
    list_pages.watch(page)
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
    list_pages: ListPages,
) -> ListEnd:
    hrefs = _card_hrefs(page)

    for scroll_index in range(max_scrolls):
        _raise_if_blocked(blocked_urls)

        current = _scroll_once(page, len(hrefs), scroll_wait_ms)
        new_hrefs = current[len(hrefs):]
        logger.info(
            "[CRAWL_WANTED_SCROLL]",
            extra={"index": scroll_index + 1, "cards": len(current)},
        )

        if not new_hrefs:
            return _end_without_growth(list_pages, len(hrefs))
        hrefs = current

        # 첫 화면만으로는 멈추지 않는다. 스크롤로 불러온 배치가 전부 아는 공고일 때만 멈춘다
        if is_caught_up(new_hrefs, known_urls):
            logger.info(
                "[CRAWL_WANTED_CAUGHT_UP]",
                extra={"index": scroll_index + 1, "cards": len(current)},
            )
            return ListEnd.CAUGHT_UP

    logger.warning(
        "[CRAWL_WANTED_SCROLL_CAP_REACHED]",
        extra={"max_scrolls": max_scrolls, "cards": len(hrefs)},
    )
    return ListEnd.SCROLL_CAP


def _end_without_growth(list_pages: ListPages, card_count: int) -> ListEnd:
    end = list_pages.end_without_growth(card_count)
    if end is ListEnd.STALLED:
        logger.warning("[CRAWL_WANTED_LIST_STALLED]", extra={"cards": card_count})
    return end


def _scroll_once(page, previous_count: int, wait_ms: int) -> List[str]:
    """한 번 스크롤하고, 카드가 늘 때까지 정해진 횟수만큼 기다린 뒤 전체 링크를 돌려준다."""
    page.evaluate("window.scrollTo(0, document.body.scrollHeight)")

    current: List[str] = []
    for _ in range(NO_GROWTH_RETRIES + 1):
        page.wait_for_timeout(wait_ms)
        current = _card_hrefs(page)
        if len(current) > previous_count:
            break
    return current


def _card_hrefs(page) -> List[str]:
    return page.eval_on_selector_all(
        CARD_SELECTOR, "elements => elements.map(e => e.getAttribute('href'))"
    )


def _raise_if_blocked(blocked_urls: List[str], cause=None) -> None:
    if blocked_urls:
        raise CollectBlockedError(f"blocked response: {blocked_urls[0]}") from cause


def _close_quietly(browser) -> None:
    """종료 실패가 원래의 차단·구조 변경 예외를 덮지 않게 한다."""
    try:
        browser.close()
    except Exception:
        logger.warning("[CRAWL_WANTED_BROWSER_CLOSE_FAILED]", exc_info=True)
