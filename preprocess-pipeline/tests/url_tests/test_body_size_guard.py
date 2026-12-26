# tests/url_tests/test_body_size_guard.py

import unittest
from unittest import mock

from url import fetcher
from url.fetcher import BodyTooLargeError
from url.fetchers import SaraminPlaywrightFetcher
from url.playwright_fetcher import PlaywrightFetcher


class ReadHtmlSizeTest(unittest.TestCase):

    def test_페이지가_크기를_속여도_읽은_본문이_크면_실패한다(self):
        # evaluate 는 페이지 JS 세계라 outerHTML getter 를 바꾸면 작은 값이 나옴
        frame = mock.Mock(
            evaluate=mock.Mock(return_value=10),
            content=mock.Mock(return_value="x" * 101),
        )

        with mock.patch.object(fetcher, "MAX_BODY_BYTES", 100):
            with self.assertRaises(BodyTooLargeError):
                PlaywrightFetcher._read_html(frame)


class SaraminTooLargeTest(unittest.TestCase):

    def test_프레임_본문이_크면_삼키지_않고_올린다(self):
        frame = mock.Mock(url="https://www.saramin.co.kr/relay/view-detail")
        frame.name = "iframe_content_0"
        frame.locator.return_value.count.return_value = 1
        page = mock.Mock(frames=[frame], main_frame=mock.Mock())
        saramin = SaraminPlaywrightFetcher()

        with mock.patch.object(saramin, "_read_html", side_effect=BodyTooLargeError("큼")):
            with self.assertRaises(BodyTooLargeError):
                saramin._extract_primary_saramin_frame_html(page)

    def test_브라우저_본문이_크면_정적_읽기_결과로_바꾸지_않는다(self):
        saramin = SaraminPlaywrightFetcher()
        shell_page = "<html><body>loading</body></html>"

        with mock.patch("playwright.sync_api.sync_playwright"), \
                mock.patch("url.fetchers.saramin_playwright_fetcher.launch_public_chromium"), \
                mock.patch.object(saramin, "_fetch_via_static_chain", return_value=shell_page), \
                mock.patch.object(saramin, "_start_deadline"), \
                mock.patch.object(saramin, "_navigate_with_fallback"), \
                mock.patch.object(saramin, "_wait_for_load"), \
                mock.patch.object(saramin, "_extract_primary_saramin_frame_html",
                                  side_effect=BodyTooLargeError("큼")):
            with self.assertRaises(BodyTooLargeError):
                saramin.fetch("https://www.saramin.co.kr/zf_user/jobs/view?rec_idx=1")


if __name__ == "__main__":
    unittest.main()
