# tests/recommend_tests/test_sync_career_documents.py
#
# 로컬 HTTP 서버로 실행기의 전송을 확인. 값은 모두 지어낸 것

import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))

from sync_career_documents import read_config, sender

from recommend.career_sync import SyncError


class _Handler(BaseHTTPRequestHandler):
    seen = []

    def do_PUT(self):
        type(self).seen.append((self.path, self.headers["X-Career-Sync-Key"]))
        self.rfile.read(int(self.headers["Content-Length"]))
        if self.path == "/moved":
            self.send_response(307)
            self.send_header("Location", "/elsewhere")
        else:
            self.send_response(204)
        self.end_headers()

    def log_message(self, format, *args):
        pass


class SenderTest(unittest.TestCase):
    def setUp(self):
        _Handler.seen = []
        server = HTTPServer(("127.0.0.1", 0), _Handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        self.send = sender(f"http://127.0.0.1:{server.server_port}", "k" * 32)

    def test_키_헤더를_붙여_보내고_빈_응답은_None(self):
        self.assertIsNone(self.send("PUT", "/ok", b"{}"))
        self.assertEqual(_Handler.seen, [("/ok", "k" * 32)])

    def test_리다이렉트는_따라가지_않고_실패한다(self):
        with self.assertRaises(SyncError):
            self.send("PUT", "/moved", b"{}")

        self.assertEqual([path for path, _ in _Handler.seen], ["/moved"])


class ReadConfigTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.path = Path(folder.name) / "career-sync.env"

    def test_두_값을_읽는다(self):
        self.path.write_text(
            "HIRELOG_CAREER_SYNC_URL=https://example.com\n"
            "HIRELOG_CAREER_SYNC_KEY = abc=def \n",
            encoding="utf-8",
        )

        self.assertEqual(
            read_config(self.path)["HIRELOG_CAREER_SYNC_KEY"],
            "abc=def",
        )

    def test_파일이나_값이_없으면_실패한다(self):
        with self.assertRaises(SyncError):
            read_config(self.path)
        self.path.write_text("HIRELOG_CAREER_SYNC_URL=https://a\n", encoding="utf-8")
        with self.assertRaises(SyncError):
            read_config(self.path)


if __name__ == "__main__":
    unittest.main()
