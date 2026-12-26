# tests/crawl_tests/test_home_relay.py

import socket
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from unittest import mock

from crawl import relay_client
from crawl.relay_client import RelayUnavailableError, pick_relay
from relay import home_relay
from relay.home_relay import RelayConfig, is_at_home, read_config

HOME = "0a:1b:2c:3d:4e:5f"
_ENV = {"RELAY_BIND": "127.0.0.1", "RELAY_PORT": "8899"}


class _Upstream(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b"wanted")

    def log_message(self, format, *args):
        pass


def _serve(test, server):
    threading.Thread(target=server.serve_forever, daemon=True).start()
    test.addCleanup(server.server_close)
    test.addCleanup(server.shutdown)
    return server.server_port


class HomeRelayTest(unittest.TestCase):

    def setUp(self):
        self.upstream_port = _serve(self, HTTPServer(("127.0.0.1", 0), _Upstream))
        # 시험 서버는 로컬이라 공개 주소 확인만 바꿔치기
        patcher = mock.patch.object(
            home_relay,
            "resolve_public",
            side_effect=lambda host, port: [("127.0.0.1", self.upstream_port)],
        )
        self.resolve = patcher.start()
        self.addCleanup(patcher.stop)
        self.gateway = HOME

    def start(self, home_gateway=HOME):
        config = RelayConfig("127.0.0.1", 0, home_gateway)
        patcher = mock.patch.object(home_relay, "gateway_mac", lambda: self.gateway)
        patcher.start()
        self.addCleanup(patcher.stop)
        return _serve(self, home_relay.create_server(config))

    def ask(self, port, request):
        with socket.create_connection(("127.0.0.1", port), timeout=5) as client:
            client.sendall(request)
            try:
                return client.recv(4096)
            except ConnectionResetError:
                return b""

    def connect(self, port, target):
        return self.ask(port, f"CONNECT {target} HTTP/1.1\r\n\r\n".encode())

    def test_원티드_HTTPS_연결만_중계한다(self):
        port = self.start()

        for host in ("www.wanted.co.kr", "wanted.co.kr", "static.wanted.co.kr"):
            with self.subTest(host):
                self.assertIn(b"200", self.connect(port, f"{host}:443"))

    def test_원티드가_아니거나_443이_아니면_연결하지_않는다(self):
        port = self.start()

        for target in (
            "example.com:443", "notwanted.co.kr:443", "wanted.co.kr.evil.com:443",
            "www.wanted.co.kr:22", "127.0.0.1:443",
        ):
            with self.subTest(target):
                self.assertNotIn(b"200", self.connect(port, target))
        self.resolve.assert_not_called()

    def test_HTTP_요청은_중계하지_않는다(self):
        port = self.start()

        answer = self.ask(port, b"GET http://www.wanted.co.kr/ HTTP/1.1\r\n\r\n")

        self.assertNotIn(b"200", answer)
        self.resolve.assert_not_called()

    def test_집을_벗어나면_상태도_연결도_거절한다(self):
        port = self.start()
        self.assertIn(b"200", self.ask(port, b"GET /health HTTP/1.1\r\n\r\n"))

        for gateway in ("aa:aa:aa:aa:aa:aa", None):
            with self.subTest(gateway):
                self.gateway = gateway
                self.assertIn(b"503", self.ask(port, b"GET /health HTTP/1.1\r\n\r\n"))
                self.assertNotIn(b"200", self.connect(port, "www.wanted.co.kr:443"))
        self.resolve.assert_not_called()

    def test_자리가_고정된_기기는_공유기를_확인하지_않는다(self):
        self.gateway = None
        port = self.start(home_gateway=None)

        self.assertIn(b"200", self.connect(port, "www.wanted.co.kr:443"))


class ConfigTest(unittest.TestCase):

    def test_맥OS가_줄여_적은_번호도_같은_공유기로_본다(self):
        with mock.patch.object(home_relay, "gateway_mac", lambda: "a:1b:2c:3d:4e:5f"):
            self.assertTrue(is_at_home(HOME))

    def test_집_공유기나_고정_여부를_정하지_않으면_시작하지_않는다(self):
        with self.assertRaises(ValueError):
            read_config(_ENV)

    def test_모든_주소에_열지_않는다(self):
        for bind in ("0.0.0.0", "::", ""):
            with self.subTest(bind), self.assertRaises(ValueError):
                read_config({**_ENV, "RELAY_BIND": bind, "RELAY_FIXED_LOCATION": "true"})

    def test_설정을_읽는다(self):
        self.assertEqual(
            read_config({**_ENV, "RELAY_HOME_GATEWAY_MAC": HOME}),
            RelayConfig("127.0.0.1", 8899, HOME),
        )
        self.assertEqual(
            read_config({**_ENV, "RELAY_FIXED_LOCATION": "true"}),
            RelayConfig("127.0.0.1", 8899, None),
        )


class PickRelayTest(unittest.TestCase):

    def pick(self, relays, alive=()):
        with mock.patch.dict("os.environ", {"CRAWL_RELAYS": relays}), mock.patch.object(
            relay_client, "_is_ready", side_effect=lambda relay: relay in alive
        ):
            return pick_relay()

    def test_설정이_없으면_중계를_쓰지_않는다(self):
        self.assertIsNone(self.pick(""))

    def test_앞의_기기를_먼저_쓰고_안_되면_다음_기기를_쓴다(self):
        relays = "desktop:8899, mac:8899"

        self.assertEqual(self.pick(relays, {"desktop:8899", "mac:8899"}), "http://desktop:8899")
        self.assertEqual(self.pick(relays, {"mac:8899"}), "http://mac:8899")

    def test_값이_있는데_주소가_없으면_직접_접속하지_않는다(self):
        with self.assertRaises(RelayUnavailableError):
            self.pick(" , ")

    def test_HTTP_가_아닌_응답을_주는_기기는_건너뛴다(self):
        with socket.socket() as server:
            server.bind(("127.0.0.1", 0))
            server.listen()
            threading.Thread(
                target=lambda: server.accept()[0].sendall(b"junk\r\n\r\n"), daemon=True
            ).start()
            port = server.getsockname()[1]
            with mock.patch.dict("os.environ", {"CRAWL_RELAYS": f"127.0.0.1:{port}"}):
                with self.assertRaises(RelayUnavailableError):
                    pick_relay()

    def test_모두_안_되면_직접_접속하지_않고_실패한다(self):
        with self.assertRaises(RelayUnavailableError):
            self.pick("desktop:8899,mac:8899")

    def test_꺼진_기기는_준비되지_않은_것으로_본다(self):
        with socket.socket() as unused:
            unused.bind(("127.0.0.1", 0))
            port = unused.getsockname()[1]
        with mock.patch.dict("os.environ", {"CRAWL_RELAYS": f"127.0.0.1:{port}"}):
            with self.assertRaises(RelayUnavailableError):
                pick_relay()


if __name__ == "__main__":
    unittest.main()
