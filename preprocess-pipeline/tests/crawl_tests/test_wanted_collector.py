# tests/crawl_tests/test_wanted_collector.py
#
# 브라우저를 띄우지 않는 판정 함수만 시험한다.

import unittest
from unittest import mock

from playwright.sync_api import Error as PlaywrightError

from crawl import wanted_collector
from crawl.list_pages import ListEnd, ListPages
from crawl.wanted_collector import (
    LIST_URLS,
    CollectBlockedError,
    DetailUnavailableError,
    _scroll_until_done,
    _visit_details,
    collect_wanted_list_html,
    is_block_response,
    is_wanted_host,
)


def _hrefs(first, last):
    return [f"/wd/{i}" for i in range(first, last + 1)]


def _urls(first, last):
    return {f"https://www.wanted.co.kr/wd/{i}" for i in range(first, last + 1)}


class _FakePage:
    """eval_on_selector_all 을 부를 때마다 다음 상태를 돌려주는 가짜 page. 마지막 상태는 반복한다."""

    def __init__(self, states):
        self._states = [list(s) for s in states]
        self._calls = 0
        self.scrolls = 0

    def eval_on_selector_all(self, *_args):
        state = self._states[min(self._calls, len(self._states) - 1)]
        self._calls += 1
        return list(state)

    def evaluate(self, *_args):
        self.scrolls += 1

    def wait_for_timeout(self, *_args):
        pass


class _ApiResponse:
    """목록 추가 로딩 응답. next_link 가 _UNREADABLE 이면 본문을 읽을 수 없음."""

    def __init__(self, next_link, ok=True):
        self.ok = ok
        self._next = next_link

    def json(self):
        if self._next is _UNREADABLE:
            raise ValueError("not json")
        return {"data": [], "links": {"next": self._next}}


_UNREADABLE = object()


def _scroll(page, max_scrolls, known_urls, list_pages=None):
    return _scroll_until_done(
        page, [], max_scrolls, 0, known_urls, list_pages or ListPages()
    )


class ScrollUntilDoneTest(unittest.TestCase):

    def test_카드가_늦게_늘어도_기다려서_이어간다(self):
        # 첫 스크롤 직후엔 안 늘다가 두 번째 확인에서 60장이 됐다
        page = _FakePage([_hrefs(1, 20), _hrefs(1, 20), _hrefs(1, 60)])

        with self.assertLogs("crawl.wanted_collector", level="INFO") as logs:
            _scroll(page, 3, set())

        scroll_logs = [r for r in logs.records if r.getMessage() == "[CRAWL_WANTED_SCROLL]"]
        self.assertEqual(scroll_logs[0].cards, 60)

    def test_새로_불러온_배치가_전부_아는_URL이면_멈춘다(self):
        page = _FakePage([_hrefs(1, 20), _hrefs(1, 60)])

        with self.assertLogs("crawl.wanted_collector", level="INFO") as logs:
            end = _scroll(page, 5, _urls(21, 60))

        messages = [r.getMessage() for r in logs.records]
        self.assertIn("[CRAWL_WANTED_CAUGHT_UP]", messages)
        self.assertIs(end, ListEnd.CAUGHT_UP)
        self.assertEqual(page.scrolls, 1)

    def test_첫_화면만_아는_URL이면_멈추지_않고_한_번_더_스크롤한다(self):
        page = _FakePage([_hrefs(1, 20), _hrefs(1, 60), _hrefs(1, 100)])

        _scroll(page, 2, _urls(1, 20))

        self.assertEqual(page.scrolls, 2)

    def test_아는_공고에_닿지_못하고_상한에서_끝나면_경고한다(self):
        page = _FakePage([_hrefs(1, 20), _hrefs(1, 60), _hrefs(1, 100)])

        with self.assertLogs("crawl.wanted_collector", level="WARNING") as logs:
            end = _scroll(page, 2, set())

        self.assertEqual(logs.records[0].getMessage(), "[CRAWL_WANTED_SCROLL_CAP_REACHED]")
        self.assertIs(end, ListEnd.SCROLL_CAP)

    def test_카드가_안_늘면_추가_로딩_결과로_끝인지_가른다(self):
        api = "https://www.wanted.co.kr/api/chaos/navigation/v1/results?limit=20&offset="
        more, last = _ApiResponse("/api/x?offset=40"), _ApiResponse(None)
        cases = (
            (17, {}, ListEnd.LAST_PAGE),
            (20, {}, ListEnd.STALLED),
            (40, {api + "20": more, api + "40": last}, ListEnd.LAST_PAGE),
            (40, {api + "20": more, api + "40": None}, ListEnd.STALLED),
            (40, {api + "20": more, api + "40": _ApiResponse(None, ok=False)}, ListEnd.STALLED),
            # 다음 쪽이 있다는데 요청이 안 나감
            (40, {api + "20": more}, ListEnd.STALLED),
            # 정상 응답인데 본문이 비었거나 모양이 바뀜
            (40, {api + "20": _ApiResponse(_UNREADABLE)}, ListEnd.STALLED),
            # 쪽 번호는 글자가 아니라 수로 비교
            (120, {api + "80": more, api + "100": last}, ListEnd.LAST_PAGE),
            (17, {"https://capi.wanted.co.kr/api/x?offset=1": None}, ListEnd.LAST_PAGE),
        )
        for cards, responses, expected in cases:
            with self.subTest(cards=cards, responses=responses):
                list_pages = ListPages()
                for url, response in responses.items():
                    list_pages.record(url, response)
                page = _FakePage([_hrefs(1, cards)])
                self.assertIs(_scroll(page, 5, set(), list_pages), expected)

    def test_실패한_쪽을_다시_받으면_끝난_것으로_본다(self):
        list_pages = ListPages()
        for response in (None, _ApiResponse(None)):
            list_pages.record("https://www.wanted.co.kr/api/x?offset=20", response)
        self.assertIs(list_pages.end_without_growth(25), ListEnd.LAST_PAGE)

    def test_차단_응답이_있으면_스크롤_전에_중단한다(self):
        page = _FakePage([_hrefs(1, 20)])

        with self.assertRaises(CollectBlockedError):
            _scroll_until_done(
                page, ["https://www.wanted.co.kr/api/x"], 5, 0, set(), ListPages()
            )
        self.assertEqual(page.scrolls, 0)


class ListLoadErrorTest(unittest.TestCase):

    def test_차단_응답을_받고_난_오류는_차단으로_올린다(self):
        # 목록 실패로 넘기면 차단된 뒤에도 다음 목록을 계속 열게 됨
        def blocked_then_broken(_browser, _url, blocked_urls, _list_pages):
            blocked_urls.append("https://www.wanted.co.kr/api/x")
            raise PlaywrightError("page closed")

        with mock.patch.object(wanted_collector, "sync_playwright"), mock.patch.object(
            wanted_collector, "_open_list_page", side_effect=blocked_then_broken
        ), self.assertRaises(CollectBlockedError):
            collect_wanted_list_html(LIST_URLS["development:0-5"], 1)


class ListUrlTest(unittest.TestCase):

    def test_개발과_고른_기획_목록을_최신순_신입에서_5년차로_본다(self):
        query = "?job_sort=job.latest_order&years=0&years=5"
        base = "https://www.wanted.co.kr/wdlist"
        self.assertEqual(
            LIST_URLS,
            {
                "development:0-5": f"{base}/518{query}",
                "product-owner:0-5": f"{base}/507/559{query}",
                "service-planner:0-5": f"{base}/507/565{query}",
                "data-analyst:0-5": f"{base}/507/656{query}",
                "ax-consultant:0-5": f"{base}/507/10809{query}",
            },
        )


class _Response:
    def __init__(self, status):
        self.status = status


class _DetailPage:
    """url 별 상태코드를 돌려주는 가짜 page."""

    def __init__(self, statuses):
        self.statuses = statuses
        self.current = None
        self.waits = []

    def goto(self, url, **_):
        self.current = url
        return _Response(self.statuses[url])

    def evaluate(self, _):
        pass

    def wait_for_function(self, *_, **__):
        pass

    def wait_for_timeout(self, ms):
        self.waits.append(ms)

    def content(self):
        return f"html:{self.current}"


class VisitDetailsTest(unittest.TestCase):

    def visit(self, statuses, blocked=()):
        page, got, failed = _DetailPage(statuses), [], []
        _visit_details(
            page,
            list(statuses),
            list(blocked),
            lambda url, html: got.append((url, html)),
            lambda url, exc: failed.append((url, type(exc))),
            7,
            wanted_collector._detail_html,
        )
        return page, got, failed

    def test_공고_사이에만_간격을_둔다(self):
        page, got, _ = self.visit({"a": 200, "b": 200})

        self.assertEqual(got, [("a", "html:a"), ("b", "html:b")])
        self.assertEqual(page.waits, [7])

    def test_내려간_공고는_실패로_알리고_다음으로_넘어간다(self):
        _, got, failed = self.visit({"a": 404, "b": 200})

        self.assertEqual(failed, [("a", DetailUnavailableError)])
        self.assertEqual([url for url, _ in got], ["b"])

    def test_차단되면_남은_공고를_열지_않는다(self):
        for status in (403, 429):
            with self.subTest(status=status), self.assertRaisesRegex(
                CollectBlockedError, f"status={status} url=a"
            ):
                self.visit({"a": status, "b": 200})

    def test_기다리는_사이_차단되면_다음_공고를_열지_않는다(self):
        blocked = []
        page = _DetailPage({"a": 200, "b": 200})
        page.wait_for_timeout = lambda _: blocked.append("https://www.wanted.co.kr/api/x")

        with self.assertRaises(CollectBlockedError):
            _visit_details(
                page, ["a", "b"], blocked, lambda *_: None, lambda *_: None, 7,
                wanted_collector._detail_html,
            )

        self.assertEqual(page.current, "a")

    def test_데이터_요청이_차단돼도_중단한다(self):
        with self.assertRaises(CollectBlockedError):
            self.visit({"a": 200}, blocked=["https://www.wanted.co.kr/api/x"])


class VisitCompaniesTest(unittest.TestCase):

    def test_회사는_태그_로딩을_기다리지_않고_15초_간격으로_읽는다(self):
        page, got = _DetailPage({"a": 200, "b": 200}), []
        page.wait_for_function = mock.Mock(side_effect=AssertionError("태그 대기"))
        with mock.patch.object(wanted_collector, "sync_playwright"), mock.patch.object(
            wanted_collector, "_launch"
        ), mock.patch.object(wanted_collector, "_new_page", return_value=page):
            wanted_collector.collect_companies(
                ["a", "b"], lambda url, _: got.append(url), mock.Mock()
            )

        self.assertEqual((got, page.waits), (["a", "b"], [15_000]))


class WantedHostTest(unittest.TestCase):

    def test_원티드와_하위_도메인만_원티드_호스트다(self):
        self.assertTrue(is_wanted_host("https://www.wanted.co.kr/wdlist"))
        self.assertTrue(is_wanted_host("https://wanted.co.kr/x"))
        self.assertTrue(is_wanted_host("https://static.wanted.co.kr/a.js"))

    def test_이름이_비슷하거나_쿼리에_담긴_URL은_원티드가_아니다(self):
        self.assertFalse(is_wanted_host("https://notwanted.co.kr/x"))
        self.assertFalse(is_wanted_host("https://evil.com/?r=wanted.co.kr"))
        self.assertFalse(is_wanted_host("https://wanted.co.kr.evil.com/x"))


class BlockResponseTest(unittest.TestCase):

    def test_원티드_문서와_데이터_요청의_403과_429만_차단이다(self):
        self.assertTrue(
            is_block_response("https://www.wanted.co.kr/wdlist", 403, "document")
        )
        self.assertTrue(
            is_block_response("https://www.wanted.co.kr/api/x", 429, "xhr")
        )
        self.assertTrue(
            is_block_response("https://www.wanted.co.kr/api/y", 403, "fetch")
        )

    def test_이미지_같은_부수_리소스의_403은_차단이_아니다(self):
        # 정적 CDN 의 없는 로고 하나가 매 회차 차단 오경보를 만들면 안 된다
        self.assertFalse(
            is_block_response("https://static.wanted.co.kr/logo.png", 403, "image")
        )
        self.assertFalse(
            is_block_response("https://static.wanted.co.kr/a.css", 403, "stylesheet")
        )

    def test_다른_상태코드와_다른_호스트는_차단이_아니다(self):
        self.assertFalse(
            is_block_response("https://www.wanted.co.kr/wdlist", 200, "document")
        )
        self.assertFalse(
            is_block_response("https://www.wanted.co.kr/wdlist", 404, "document")
        )
        self.assertFalse(
            is_block_response("https://cdn.example.com/a.png", 403, "document")
        )


if __name__ == "__main__":
    unittest.main()
