"""사용자가 준 URL 을 읽을 때 거치는 중계기. 공개 인터넷 주소로만 연결

리다이렉트, 페이지 안 요청, 확인 뒤 바뀌는 DNS 까지 한 자리에서 막으려고 URL 검사 대신 연결 시점에 검사.
Playwright 의 route 는 리다이렉트된 요청을 가로채지 못함.
"""
from __future__ import annotations

import ipaddress
import logging
import os
import select
import socket
import struct
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

logger = logging.getLogger(__name__)

CONNECT_TIMEOUT_SECONDS = 10
IDLE_TIMEOUT_SECONDS = 60
CHUNK_BYTES = 65536
# 브라우저의 페이지 열기 제한 60초보다 길게
MAX_CONNECTION_SECONDS = 90
MAX_CONNECTION_BYTES = 50 * 1024 * 1024
# IPv4 를 끝 32비트에 담는 IPv6 대역. 표준 라이브러리는 공개 주소로 봄
_IPV4_IN_IPV6 = tuple(ipaddress.ip_network(net) for net in ("::/96", "::ffff:0:0:0/96", "64:ff9b::/96"))

# 사업자 망 안에서만 쓰는 대역(SRv6 SID, RFC 9602). 표준 라이브러리는 공개 주소로 봄
_SRV6_SIDS = ipaddress.ip_network("5f00::/16")

_lock = threading.Lock()
_server: "_ProxyServer | None" = None


class PrivateAddressError(OSError):
    """공개 인터넷 주소가 아닌 목적지"""


class ConnectionLimitError(OSError):
    """연결 하나가 쓸 수 있는 시간이나 크기를 넘음"""


class _Allowance:
    """연결 하나에 남은 시간과 크기. 읽기 제한시간은 조금씩 끝없이 보내는 응답을 못 막음"""

    def __init__(self, seconds: int, size: int):
        self._seconds = seconds
        self._size = size
        self._deadline = time.monotonic() + seconds
        self._bytes_left = size

    def wait_seconds(self) -> float:
        left = self._deadline - time.monotonic()
        if left <= 0:
            raise ConnectionLimitError(f"{self._seconds}초 초과")
        return min(left, IDLE_TIMEOUT_SECONDS)

    def spend(self, size: int) -> None:
        self._bytes_left -= size
        if self._bytes_left < 0:
            raise ConnectionLimitError(f"{self._size}바이트 초과")


def is_public(address: str) -> bool:
    ip = ipaddress.ip_address(address)
    ip = getattr(ip, "ipv4_mapped", None) or ip
    if any(ip in network for network in _IPV4_IN_IPV6):
        ip = ipaddress.IPv4Address(int(ip) & 0xFFFFFFFF)
    if ip in _SRV6_SIDS:
        return False
    return ip.is_global and not ip.is_multicast and not getattr(ip, "is_site_local", False)


def resolve_public(host: str, port: int) -> list[tuple[str, int]]:
    """확인한 주소를 그대로 돌려줘 연결 때 이름을 다시 찾지 않게 함"""
    addresses = [str(info[4][0]) for info in socket.getaddrinfo(host, port, type=socket.SOCK_STREAM)]
    if not addresses or not all(is_public(address) for address in addresses):
        raise PrivateAddressError(f"공개 주소가 아님: {host}")
    return [(address, port) for address in dict.fromkeys(addresses)]


class _ProxyServer(ThreadingHTTPServer):
    daemon_threads = True
    # 기본값 5 는 동시 연결 32건부터 일부를 거부
    request_queue_size = 128


def proxy_url() -> str:
    """중계기 주소. 프로세스마다 처음 부를 때 한 번 시작"""
    global _server
    with _lock:
        if _server is None:
            _server = _ProxyServer(("127.0.0.1", 0), _ProxyHandler)
            threading.Thread(target=_server.serve_forever, name="public-proxy", daemon=True).start()
        return f"http://127.0.0.1:{_server.server_port}"


def _connect_any(addresses: list[tuple[str, int]]) -> socket.socket:
    """앞 주소가 안 되면 다음 주소로. IPv6 가 안 되는 서버에서 IPv6 가 먼저 나오는 이름이 있음"""
    for address in addresses[:-1]:
        try:
            return socket.create_connection(address, timeout=CONNECT_TIMEOUT_SECONDS)
        except OSError:
            logger.info("다음 주소로 다시 연결", extra={"address": address[0]}, exc_info=True)
    return socket.create_connection(addresses[-1], timeout=CONNECT_TIMEOUT_SECONDS)


def requests_proxies() -> dict[str, str]:
    url = proxy_url()
    return {"http": url, "https": url}


def launch_public_chromium(playwright, headless: bool):
    """중계기로만 나가는 브라우저"""
    return playwright.chromium.launch(
        headless=headless,
        # Chromium 은 기본으로 localhost 를 프록시 없이 직접 연결
        proxy={"server": proxy_url(), "bypass": "<-loopback>"},
        # WebRTC 의 UDP 는 프록시를 거치지 않음
        args=["--force-webrtc-ip-handling-policy=disable_non_proxied_udp"],
    )


def require_http(url: str) -> None:
    """file: 같은 주소는 중계기를 거치지 않고 서버 안의 파일을 읽음"""
    scheme = urlsplit(url).scheme
    if scheme not in ("http", "https"):
        raise ValueError(f"http, https 주소만 읽을 수 있음: {scheme or '방식 없음'}")


class _ProxyHandler(BaseHTTPRequestHandler):
    timeout = IDLE_TIMEOUT_SECONDS

    def _new_allowance(self) -> _Allowance:
        return _Allowance(MAX_CONNECTION_SECONDS, MAX_CONNECTION_BYTES)

    def do_CONNECT(self):
        target = urlsplit(f"//{self.path}")
        upstream = self._connect(target.hostname, target.port or 443)
        if upstream is None:
            return
        with upstream:
            self.send_response_only(200, "Connection Established")
            self.end_headers()
            self._relay(upstream)

    def _forward(self):
        target = urlsplit(self.path)
        upstream = self._connect(target.hostname, target.port or 80)
        if upstream is None:
            return
        with upstream:
            allowance = self._new_allowance()
            upstream.settimeout(allowance.wait_seconds())
            upstream.sendall(self._request_bytes(target))
            while chunk := self._receive(upstream, allowance):
                self.connection.sendall(chunk)

    do_GET = do_HEAD = do_POST = do_PUT = do_PATCH = do_DELETE = do_OPTIONS = _forward

    @staticmethod
    def _receive(upstream: socket.socket, allowance: _Allowance) -> bytes:
        upstream.settimeout(allowance.wait_seconds())
        try:
            chunk = upstream.recv(CHUNK_BYTES)
        except TimeoutError as error:
            # TimeoutError 는 BaseHTTPRequestHandler 가 삼켜 정상 종료로 닫음
            raise ConnectionLimitError("응답을 기다리다 시간 초과") from error
        allowance.spend(len(chunk))
        return chunk

    def _connect(self, host: str | None, port: int) -> socket.socket | None:
        """실패하면 응답 없이 끊음. 오류 응답을 주면 브라우저가 그 글을 페이지 내용으로 읽음"""
        self.close_connection = True
        try:
            return _connect_any(resolve_public(host or "", port))
        except PrivateAddressError:
            logger.warning("공개 주소가 아닌 요청 거부", extra={"host": host, "port": port})
        except OSError:
            logger.warning("목적지 연결 실패", extra={"host": host, "port": port}, exc_info=True)
        return None

    def _request_bytes(self, target) -> bytes:
        path = (target.path or "/") + (f"?{target.query}" if target.query else "")
        lines = [f"{self.command} {path} HTTP/1.1"]
        lines += [f"{name}: {value}" for name, value in self.headers.items()
                  if name.lower() not in ("connection", "proxy-connection", "proxy-authorization")]
        lines += ["Connection: close", "", ""]
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        return "\r\n".join(lines).encode("latin-1") + body

    def _relay(self, upstream: socket.socket) -> None:
        peers = {self.connection: upstream, upstream: self.connection}
        allowance = self._new_allowance()
        while True:
            readable, _, _ = select.select(list(peers), [], [], allowance.wait_seconds())
            if not readable:
                raise ConnectionLimitError("주고받는 데이터 없음")
            for source in readable:
                chunk = source.recv(CHUNK_BYTES)
                if not chunk:
                    return
                allowance.spend(len(chunk))
                peers[source].sendall(chunk)

    def handle(self):
        try:
            super().handle()
        except ConnectionLimitError:
            logger.warning("중계 한도 초과로 끊음", extra={"target": self.path}, exc_info=True)
            self._reset()
        except OSError:
            logger.debug("중계 연결 끊김", exc_info=True)
            self._reset()

    def _reset(self) -> None:
        """정상 종료로 닫으면 길이를 안 알린 응답이 잘린 채 성공으로 읽힘"""
        try:
            self.connection.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack("ii", 1, 0))
        except OSError:
            logger.debug("상대가 먼저 끊음", exc_info=True)
        os.close(self.connection.detach())

    def log_message(self, format, *args):
        pass
