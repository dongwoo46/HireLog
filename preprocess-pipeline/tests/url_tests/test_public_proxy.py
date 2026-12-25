import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from unittest import mock

import requests

from url import public_proxy
from url.fetcher import UrlFetcher
from url.playwright_fetcher import PlaywrightFetcher

PAGE = "<html><body>자격요건 내부 문서</body></html>".encode()


class InternalServer(BaseHTTPRequestHandler):
    paths: list[str] = []

    def do_GET(self):
        self.paths.append(self.path)
        if self.path == "/redirect":
            self.send_response(302)
            self.send_header("Location", f"http://127.0.0.1:{self.server.server_port}/secret")
            self.end_headers()
            return
        body = PAGE
        if self.path == "/embeds":
            body = f'<img src="http://127.0.0.1:{self.server.server_port}/secret">'.encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


class PublicAddressTest(unittest.TestCase):
    def test_내부에서만_쓰는_주소는_공개_주소가_아니다(self):
        for address in ("127.0.0.1", "10.0.1.6", "172.18.0.2", "192.168.0.1", "169.254.169.254",
                        "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1"):
            with self.subTest(address):
                self.assertFalse(public_proxy.is_public(address))

    def test_인터넷_주소는_공개_주소다(self):
        for address in ("8.8.8.8", "2001:4860:4860::8888"):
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
            return ("127.0.0.1", port) if host == "public.test" else original(host, port)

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
