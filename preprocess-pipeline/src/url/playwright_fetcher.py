# src/url/playwright_fetcher.py

import logging
import os
import signal
import threading
import time

from url.fetcher import require_body_size
from url.public_proxy import launch_public_chromium, require_http

logger = logging.getLogger(__name__)

# 브라우저로 한 주소를 읽는 전체 시간. 사람인의 두 주소 재시도(약 200초)보다 길게 잡음
FETCH_DEADLINE_SECONDS = 240

# Playwright 설치 여부 확인
_PLAYWRIGHT_AVAILABLE = False
try:
    from playwright.sync_api import sync_playwright
    _PLAYWRIGHT_AVAILABLE = True
except ImportError:
    logger.warning(
        "Playwright not installed. JS rendering will not be available. "
        "Install with: pip install playwright && playwright install chromium"
    )


# "더보기" 버튼 텍스트 패턴 (한국어 + 영어)
EXPAND_BUTTON_TEXTS = [
    # 한국어 (Wanted 등)
    "상세 정보 더 보기",
    "상세정보 더보기",
    "상세정보 더 보기",
    "더보기",
    "더 보기",
    "자세히 보기",
    "자세히보기",
    "펼치기",
    "전체보기",
    "전체 보기",
    "내용 더보기",
    "내용 더 보기",
    "접기",  # 이미 펼쳐진 상태일 수 있음
    # 영어
    "Show more",
    "View more",
    "Read more",
    "See more",
    "Expand",
    "Load more",
    "See full description",
    "View full description",
]


class PlaywrightFetcher:
    """
    Playwright 기반 동적 페이지 Fetcher

    책임:
    - JavaScript 렌더링이 필요한 페이지 fetch
    - "더보기" 버튼 자동 클릭으로 숨겨진 콘텐츠 로드
    - headless 브라우저로 페이지 로드 후 HTML 반환

    비책임:
    - HTML 파싱 / 의미 추출 ❌
    - 렌더링 필요 여부 판단 ❌ (UrlFetcher에서 결정)
    """

    def __init__(self, timeout: int = 60000, headless: bool = True):
        """
        Args:
            timeout: 페이지 로드 타임아웃 (밀리초), 기본 60초
            headless: headless 모드 여부
        """
        self.timeout = timeout
        self.headless = headless

    def is_available(self) -> bool:
        """Playwright 사용 가능 여부 반환"""
        return _PLAYWRIGHT_AVAILABLE

    def fetch(self, url: str) -> str:
        """
        URL에서 JavaScript 렌더링된 HTML을 반환한다.
        "더보기" 버튼이 있으면 자동으로 클릭하여 전체 콘텐츠를 로드한다.

        Args:
            url: 대상 URL

        Returns:
            렌더링된 HTML 문자열

        Raises:
            RuntimeError: Playwright 미설치 시
            Exception: 브라우저 오류
        """
        require_http(url)
        if not _PLAYWRIGHT_AVAILABLE:
            raise RuntimeError(
                "Playwright is not installed. "
                "Install with: pip install playwright && playwright install chromium"
            )

        try:
            with sync_playwright() as p:
                browser = launch_public_chromium(p, self.headless)
                deadline = self._start_deadline(browser)

                try:
                    context = browser.new_context(
                        user_agent=(
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                            "AppleWebKit/537.36 (KHTML, like Gecko) "
                            "Chrome/120.0.0.0 Safari/537.36"
                        ),
                        viewport={"width": 1920, "height": 1080}
                    )
                    page = context.new_page()

                    # 페이지 로드 (domcontentloaded로 먼저 대기)
                    page.goto(url, wait_until="domcontentloaded", timeout=self.timeout)

                    # 추가 대기 (동적 콘텐츠 로드 완료 대기)
                    time.sleep(2)  # JS 렌더링 대기

                    # networkidle 대기 시도 (최대 10초)
                    self._wait_for_load(page, "networkidle", 10000)

                    time.sleep(1)  # 추가 대기

                    # 페이지 스크롤 (lazy load 콘텐츠 로드)
                    self._scroll_page(page)

                    # "더보기" 버튼 클릭 (숨겨진 콘텐츠 로드)
                    self._click_expand_buttons(page)

                    # 최종 대기
                    time.sleep(0.5)

                    # 렌더링된 HTML 반환
                    html = self._read_html(page)

                    logger.info(
                        "Playwright fetch succeeded",
                        extra={"url": url, "html_length": len(html)},
                    )

                    return html

                finally:
                    deadline.cancel()
                    browser.close()

        except Exception:
            logger.exception("Playwright fetch failed", extra={"url": url})
            raise

    @staticmethod
    def _start_deadline(browser) -> threading.Timer:
        """
        시간이 지나면 브라우저를 끝냄. 기다리던 호출은 «브라우저 닫힘» 오류로 풀림

        페이지 스크립트가 끝나지 않으면 evaluate·content 에는 제한시간이 없고,
        동기 API 라 다른 스레드에서 browser.close() 를 부를 수 없음
        """
        processes = browser.new_browser_cdp_session().send("SystemInfo.getProcessInfo")
        pid = next(p["id"] for p in processes["processInfo"] if p["type"] == "browser")
        # Playwright 는 브라우저를 새 프로세스 그룹으로 띄움. 그룹째 끝내야 화면 프로세스가 남지 않음
        timer = threading.Timer(FETCH_DEADLINE_SECONDS, os.killpg, (pid, signal.SIGKILL))
        timer.daemon = True
        timer.start()
        return timer

    @staticmethod
    def _read_html(frame) -> str:
        """크기를 먼저 재서 큰 본문은 파이썬으로 옮기지 않음"""
        require_body_size(frame.evaluate("() => document.documentElement.outerHTML.length"))
        html = frame.content()
        # evaluate 는 페이지 JS 세계라 outerHTML getter 를 바꾸면 작은 값이 나옴
        require_body_size(len(html))
        return html

    def _wait_for_load(self, page, state: str, timeout_ms: int) -> None:
        """추가 로딩 대기. 끝나지 않아도 지금까지 열린 화면으로 진행"""
        try:
            page.wait_for_load_state(state, timeout=timeout_ms)
        except Exception:
            logger.warning("Page load wait failed", extra={"state": state}, exc_info=True)

    def _scroll_page(self, page) -> None:
        """페이지를 스크롤하여 lazy load 콘텐츠를 로드한다."""
        try:
            # 페이지 끝까지 스크롤
            page.evaluate("""
                () => {
                    window.scrollTo(0, document.body.scrollHeight / 2);
                }
            """)
            time.sleep(0.3)

            page.evaluate("""
                () => {
                    window.scrollTo(0, document.body.scrollHeight);
                }
            """)
            time.sleep(0.3)

            # 다시 위로 스크롤 (버튼이 위에 있을 수 있음)
            page.evaluate("""
                () => {
                    window.scrollTo(0, 0);
                }
            """)
            time.sleep(0.3)

        except Exception:
            logger.warning("Page scroll failed", exc_info=True)

    def _click_expand_buttons(self, page) -> int:
        """
        페이지에서 "더보기" 버튼들을 찾아 클릭한다.

        Returns:
            클릭한 버튼 개수
        """
        clicked_count = 0

        for text in EXPAND_BUTTON_TEXTS:
            # 방법 1: get_by_role("button")으로 버튼 직접 탐색 (RECOMMENDED)
            try:
                button_locator = page.get_by_role("button", name=text)
                if button_locator.count() > 0:
                    for i in range(button_locator.count()):
                        try:
                            btn = button_locator.nth(i)
                            if btn.is_visible():
                                btn.scroll_into_view_if_needed()
                                time.sleep(0.2)
                                btn.click(timeout=3000)
                                clicked_count += 1
                                logger.debug(
                                    "Expand button clicked",
                                    extra={"method": "role", "text": text, "index": i},
                                )
                                time.sleep(1)
                                self._wait_for_load(page, "networkidle", 3000)
                                break
                        except Exception:
                            logger.warning("Expand button click failed", extra={"text": text}, exc_info=True)
                            continue
                    if clicked_count > 0:
                        continue  # 이 텍스트 패턴은 성공, 다음 패턴으로
            except Exception:
                logger.warning("Expand button search failed", extra={"text": text}, exc_info=True)

            # 방법 2: get_by_text 후 부모 button 찾아 클릭
            try:
                locator = page.get_by_text(text, exact=False)
                count = locator.count()

                if count > 0:
                    for i in range(count):
                        try:
                            element = locator.nth(i)
                            if element.is_visible():
                                element.scroll_into_view_if_needed()
                                time.sleep(0.2)

                                # 부모 중 button/[role=button]/a 요소 찾아 클릭
                                clickable = element.locator(
                                    "xpath=ancestor::button | ancestor::*[@role='button'] | ancestor::a"
                                ).first

                                if clickable.count() > 0 and clickable.is_visible():
                                    clickable.click(timeout=3000)
                                    logger.debug(
                                        "Expand button clicked",
                                        extra={"method": "ancestor", "text": text, "index": i},
                                    )
                                else:
                                    # 부모 button이 없으면 원래 요소 클릭
                                    element.click(timeout=3000)
                                    logger.debug(
                                        "Expand button clicked",
                                        extra={"method": "direct", "text": text, "index": i},
                                    )

                                clicked_count += 1
                                time.sleep(1)
                                self._wait_for_load(page, "networkidle", 3000)
                                break

                        except Exception:
                            logger.warning("Expand button click failed", extra={"text": text}, exc_info=True)
                            continue

            except Exception:
                logger.warning("Expand button search failed", extra={"text": text}, exc_info=True)
                continue

        # 방법 2: JavaScript로 직접 클릭 (fallback)
        if clicked_count == 0:
            clicked_count += self._click_expand_buttons_js(page)

        if clicked_count > 0:
            logger.info("Expand buttons clicked", extra={"clicked_count": clicked_count})

        return clicked_count

    def _click_expand_buttons_js(self, page) -> int:
        """JavaScript로 더보기 버튼을 찾아 클릭한다."""
        try:
            result = page.evaluate("""
                () => {
                    const patterns = [
                        '상세 정보 더 보기', '상세정보 더보기', '더보기', '더 보기',
                        'Show more', 'View more', 'Read more', 'See more', 'Expand'
                    ];

                    let clicked = 0;

                    // 모든 클릭 가능한 요소 검색
                    const elements = document.querySelectorAll('button, a, span, div, [role="button"]');

                    for (const el of elements) {
                        const text = el.textContent?.trim() || '';

                        for (const pattern of patterns) {
                            if (text.includes(pattern) || text === pattern) {
                                // 요소가 보이는지 확인
                                const rect = el.getBoundingClientRect();
                                if (rect.width > 0 && rect.height > 0) {
                                    try {
                                        el.click();
                                        clicked++;
                                        console.log('[JS_CLICK]', pattern, el.tagName);
                                        break;
                                    } catch (e) {
                                        console.log('[JS_CLICK_ERROR]', e);
                                    }
                                }
                            }
                        }
                    }

                    return clicked;
                }
            """)

            if result > 0:
                logger.debug("JS expand buttons clicked", extra={"clicked_count": result})
                time.sleep(1)
                self._wait_for_load(page, "networkidle", 3000)

            return result

        except Exception:
            logger.warning("JS expand click failed", exc_info=True)
            return 0
