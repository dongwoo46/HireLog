# tests/url_tests/test_saramin_playwright_fetcher.py

import threading
import time
import unittest
from http.server import HTTPServer
from unittest import mock

from playwright.sync_api import Error as PlaywrightError

from tests.url_tests.test_public_proxy import InternalServer
from url import playwright_fetcher, public_proxy
from url.fetchers import SaraminPlaywrightFetcher


class SaraminDeadlineTest(unittest.TestCase):
    def setUp(self):
        self.server = HTTPServer(("127.0.0.1", 0), InternalServer)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)
        original = public_proxy.resolve_public

        def resolve(host, port):
            return [("127.0.0.1", port)] if host == "public.test" else original(host, port)

        patcher = mock.patch.object(public_proxy, "resolve_public", side_effect=resolve)
        patcher.start()
        self.addCleanup(patcher.stop)

    def test_스크립트가_끝나지_않으면_전체_시간에서_끊고_실패로_끝낸다(self):
        # 공고 표시가 없는 본문이라 정적 읽기로 되돌아갈 것도 없음
        url = f"http://public.test:{self.server.server_port}/hang"
        started = time.monotonic()
        with mock.patch.object(playwright_fetcher, "FETCH_DEADLINE_SECONDS", 6):
            with self.assertRaises(PlaywrightError):
                SaraminPlaywrightFetcher(timeout=10000).fetch(url)
        self.assertLess(time.monotonic() - started, 50)


if __name__ == "__main__":
    unittest.main()
