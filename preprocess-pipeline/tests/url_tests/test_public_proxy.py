import gzip
import socket
import sys
import threading
import time
import tracemalloc
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from unittest import mock

import requests

from embedding import admin_router
from url import fetcher, playwright_fetcher, public_proxy
from url.fetcher import UrlFetcher
from url.fetchers import SaraminPlaywrightFetcher
from url.playwright_fetcher import PlaywrightFetcher

# 시험 환경에 없는 큰 OCR 라이브러리. 내려받기 시험에는 쓰지 않음
OCR_LIBRARIES = ("paddleocr", "cv2", "numpy", "wordfreq", "symspellpy", "rapidfuzz")
with mock.patch.dict(sys.modules, {name: mock.MagicMock() for name in OCR_LIBRARIES}):
    from ocr import pipeline as ocr_pipeline

PAGE = "<html><body>자격요건 내부 문서</body></html>".encode()
UNPACKED_BYTES = 64 * 1024 * 1024
# 시험 서버가 같은 프로세스라 측정 중에 만들면 메모리에 함께 잡힘
PACKED_BODY = gzip.compress(bytes(UNPACKED_BYTES))
WEBRTC_PAGE = """<script>
const pc = new RTCPeerConnection({iceServers: [{urls: "stun:%s:%d"}]});
pc.createDataChannel("x");
pc.createOffer().then(offer => pc.setLocalDescription(offer));
</script>"""


HANG_PAGE = b"<script>setTimeout(function () { for (;;) {} }, 500)</script>"


class InternalServer(BaseHTTPRequestHandler):
    paths: list[str] = []
    webrtc_page = ""

    def do_GET(self):
        self.paths.append(self.path)
        if self.path == "/big-redirect":
            self.redirect("/page", PACKED_BODY)
            return
        if self.path == "/loop":
            self.redirect("/loop")
            return
        if self.path == "/redirect":
            self.send_response(302)
            self.send_header("Location", f"http://127.0.0.1:{self.server.server_port}/secret")
            self.end_headers()
            return
        if self.path == "/drip":
            self.drip()
            return
        if self.path == "/slow":
            time.sleep(0.8)
        body = PAGE
        if self.path == "/webrtc":
            body = self.webrtc_page.encode()
        if self.path == "/hang":
            body = HANG_PAGE
        if self.path == "/embeds":
            body = f'<img src="http://127.0.0.1:{self.server.server_port}/secret">'.encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def redirect(self, location, body=b""):
        self.send_response(302)
        self.send_header("Location", location)
        self.send_header("Content-Encoding", "gzip" if body else "identity")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def drip(self):
        """길이를 알리지 않고 한 글자씩 보내는 응답. 읽기 제한시간에는 걸리지 않음"""
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.end_headers()
        try:
            for _ in range(30):
                self.wfile.write(b"a")
                time.sleep(0.1)
        except OSError:
            self.close_connection = True

    def log_message(self, *args):
        pass


class PublicAddressTest(unittest.TestCase):
    def test_내부에서만_쓰는_주소는_공개_주소가_아니다(self):
        for address in ("127.0.0.1", "10.0.1.6", "172.18.0.2", "192.168.0.1", "169.254.169.254",
                        "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1",
                        "::127.0.0.1", "::ffff:0:127.0.0.1", "64:ff9b::7f00:1", "64:ff9b::a9fe:a9fe",
                        "2002:7f00:1::", "fec0::1", "5f00::1"):
            with self.subTest(address):
                self.assertFalse(public_proxy.is_public(address))

    def test_인터넷_주소는_공개_주소다(self):
        for address in ("8.8.8.8", "2001:4860:4860::8888", "64:ff9b::808:808"):
            with self.subTest(address):
                self.assertTrue(public_proxy.is_public(address))

    def test_이름이_내부_주소를_하나라도_가리키면_거부한다(self):
        found = [(2, 1, 6, "", ("8.8.8.8", 80)), (2, 1, 6, "", ("10.0.0.1", 80))]
        with mock.patch.object(public_proxy.socket, "getaddrinfo", return_value=found):
            with self.assertRaises(public_proxy.PrivateAddressError):
                public_proxy.resolve_public("mixed.example.com", 80)


class FetchThroughProxyTest(unittest.TestCase):
    def setUp(self):
        self.server = HTTPServer(("127.0.0.1", 0), InternalServer)
        InternalServer.paths = []
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)
        self.port = self.server.server_port

    def allow_public_name(self):
        """public.test 만 공개 주소로 치고 시험 서버로 연결"""
        original = public_proxy.resolve_public

        def resolve(host, port):
            return [("127.0.0.1", port)] if host == "public.test" else original(host, port)

        patcher = mock.patch.object(public_proxy, "resolve_public", side_effect=resolve)
        patcher.start()
        self.addCleanup(patcher.stop)

    def test_정적_수집은_내부_주소에_닿지_않는다(self):
        for host in ("127.0.0.1", "localhost", "[::1]"):
            for scheme in ("http", "https"):
                with self.subTest(f"{scheme} {host}"), self.assertRaises(requests.RequestException):
                    UrlFetcher(timeout=5).fetch(f"{scheme}://{host}:{self.port}/secret")
        self.assertEqual([], InternalServer.paths)

    def test_정적_수집은_공개_주소를_읽고_내부로_넘기는_응답은_따라가지_않는다(self):
        self.allow_public_name()
        self.assertIn("자격요건", UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/page"))
        with self.assertRaises(requests.RequestException):
            UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/redirect")
        self.assertEqual(["/page", "/redirect"], InternalServer.paths)

    def test_첫_주소에_연결할_수_없으면_다음_주소로_읽는다(self):
        addresses = [("::1", self.port), ("127.0.0.1", self.port)]
        with mock.patch.object(public_proxy, "resolve_public", return_value=addresses):
            self.assertIn("자격요건", UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/page"))

    def test_연결이_한꺼번에_몰려도_대기열에서_버리지_않는다(self):
        public_proxy.proxy_url()
        self.assertGreaterEqual(public_proxy._server.request_queue_size, 128)

    def test_이미지_내려받기도_내부_주소에_닿지_않는다(self):
        url = f"http://127.0.0.1:{self.port}/secret"
        self.assertIsNone(admin_router._download_encode(url, UrlFetcher()))
        self.assertIn("error", ocr_pipeline._download_remote_image_to_temp(url))
        self.assertEqual([], InternalServer.paths)

    def test_너무_큰_응답은_다_받지_않고_실패로_끝낸다(self):
        self.allow_public_name()
        with mock.patch.object(fetcher, "MAX_BODY_BYTES", len(PAGE) - 1):
            with self.assertRaises(fetcher.BodyTooLargeError):
                UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/page")
            found = ocr_pipeline._download_remote_image_to_temp(f"http://public.test:{self.port}/page")
        self.assertIn("너무 큼", found["error"])

    def test_다른_주소로_넘기는_응답의_본문은_풀지_않는다(self):
        self.allow_public_name()
        tracemalloc.start()
        self.addCleanup(tracemalloc.stop)
        html = UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/big-redirect")
        peak = tracemalloc.get_traced_memory()[1]
        self.assertIn("자격요건", html)
        self.assertLess(peak, UNPACKED_BYTES // 4)

    def test_끝없이_넘기는_주소는_횟수에서_끊는다(self):
        self.allow_public_name()
        with self.assertRaises(requests.TooManyRedirects):
            UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/loop")
        self.assertEqual(fetcher.MAX_REDIRECTS + 1, len(InternalServer.paths))

    def test_브라우저가_읽은_본문도_크기를_제한한다(self):
        self.allow_public_name()
        with mock.patch.object(fetcher, "MAX_BODY_BYTES", 10):
            with self.assertRaises(fetcher.BodyTooLargeError):
                PlaywrightFetcher(timeout=10000).fetch(f"http://public.test:{self.port}/page")

    def test_브라우저는_http_가_아닌_주소를_열지_않는다(self):
        for browser in (PlaywrightFetcher(timeout=5000), SaraminPlaywrightFetcher(timeout=5000)):
            for url in ("file:///etc/hostname", "view-source:file:///etc/hostname", "data:text/html,x"):
                with self.subTest(f"{type(browser).__name__} {url}"), self.assertRaises(ValueError):
                    browser.fetch(url)

    def test_브라우저의_WebRTC_는_중계기를_건너뛰지_못한다(self):
        self.allow_public_name()
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as route:
            route.connect(("8.8.8.8", 53))
            own_address = route.getsockname()[0]
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as stun:
            stun.bind(("0.0.0.0", 0))
            stun.settimeout(0.5)
            page = WEBRTC_PAGE % (own_address, stun.getsockname()[1])
            with mock.patch.object(InternalServer, "webrtc_page", page):
                PlaywrightFetcher(timeout=10000).fetch(f"http://public.test:{self.port}/webrtc")
            with self.assertRaises(TimeoutError):
                stun.recvfrom(1024)

    def test_조금씩_끝없이_보내는_응답은_전체_시간에서_끊고_실패로_끝낸다(self):
        self.allow_public_name()
        started = time.monotonic()
        with mock.patch.object(public_proxy, "MAX_CONNECTION_SECONDS", 0.5):
            with self.assertRaises(requests.RequestException):
                UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/drip")
        self.assertLess(time.monotonic() - started, 2)

    def test_연결_하나로_받는_양이_넘으면_실패로_끝낸다(self):
        self.allow_public_name()
        with mock.patch.object(public_proxy, "MAX_CONNECTION_BYTES", 10):
            with self.assertRaises(requests.RequestException):
                UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/drip")

    def test_연결_제한시간보다_늦게_오는_응답도_끝까지_읽는다(self):
        self.allow_public_name()
        with mock.patch.object(public_proxy, "CONNECT_TIMEOUT_SECONDS", 0.3):
            self.assertIn("자격요건", UrlFetcher(timeout=5).fetch(f"http://public.test:{self.port}/slow"))

    def test_페이지_스크립트가_끝나지_않으면_전체_시간에서_끊고_실패로_끝낸다(self):
        self.allow_public_name()
        started = time.monotonic()
        with mock.patch.object(playwright_fetcher, "FETCH_DEADLINE_SECONDS", 6, create=True):
            with self.assertRaises(Exception):
                PlaywrightFetcher(timeout=10000).fetch(f"http://public.test:{self.port}/hang")
        self.assertLess(time.monotonic() - started, 40)

    def test_브라우저_수집도_내부_주소에_닿지_않는다(self):
        with self.assertRaises(Exception):
            PlaywrightFetcher(timeout=10000).fetch(f"http://127.0.0.1:{self.port}/secret")
        self.assertEqual([], InternalServer.paths)

    def test_브라우저는_리다이렉트와_페이지_안_요청으로도_내부에_닿지_않는다(self):
        self.allow_public_name()
        fetcher = PlaywrightFetcher(timeout=10000)
        with self.assertRaises(Exception):
            fetcher.fetch(f"http://public.test:{self.port}/redirect")
        fetcher.fetch(f"http://public.test:{self.port}/embeds")
        self.assertIn("/embeds", InternalServer.paths)
        self.assertNotIn("/secret", InternalServer.paths)


if __name__ == "__main__":
    unittest.main()
