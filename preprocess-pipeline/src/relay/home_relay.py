# src/relay/home_relay.py
#
# 집 기기에서 도는 원티드 전용 중계기. 운영 서버의 원티드 접속만 집 IP 로 내보냄.
# 실행: python -m relay.home_relay (표준 라이브러리만 사용)
# 맥에서는 /usr/bin/python3(3.9) 로 실행. Homebrew 파이썬에는 macOS 가 공유기 MAC 을 숨겨 늘 거절함
#
# 환경변수:
#   RELAY_BIND              필수. 이 기기의 Tailscale 주소. 모든 주소에 여는 값은 거부
#   RELAY_PORT              선택. 기본 8899
#   RELAY_HOME_GATEWAY_MAC  들고 다니는 기기는 필수. 집 공유기의 MAC. 다르면 중계 거절
#   RELAY_FIXED_LOCATION    집에만 있는 기기는 true. 위 확인을 생략

import ipaddress
import logging
import os
import platform
import re
import subprocess
from dataclasses import dataclass
from http.server import ThreadingHTTPServer
from typing import Mapping, Optional
from urllib.parse import urlsplit

from url.public_proxy import (
    PrivateAddressError,
    _Allowance,
    _connect_any,
    _ProxyHandler,
    resolve_public,
)

logger = logging.getLogger("relay.home_relay")

DEFAULT_PORT = 8899
HTTPS_PORT = 443
COMMAND_TIMEOUT_SECONDS = 5
# 브라우저가 본문 25건을 읽는 동안 연결 하나를 계속 씀
MAX_CONNECTION_SECONDS = 30 * 60
MAX_CONNECTION_BYTES = 300 * 1024 * 1024
_MAC = re.compile(r"\b(?:[0-9a-f]{1,2}:){5}[0-9a-f]{1,2}\b", re.IGNORECASE)


@dataclass(frozen=True)
class RelayConfig:
    bind: str
    port: int
    # None 이면 집에만 있는 기기
    home_gateway: Optional[str]


def read_config(env: Mapping[str, str]) -> RelayConfig:
    bind = env.get("RELAY_BIND", "").strip()
    if not bind or ipaddress.ip_address(bind).is_unspecified:
        raise ValueError("RELAY_BIND must be one specific address")
    home_gateway = env.get("RELAY_HOME_GATEWAY_MAC", "").strip() or None
    fixed = env.get("RELAY_FIXED_LOCATION", "").strip().lower() == "true"
    if (home_gateway is None) != fixed:
        raise ValueError("set exactly one of RELAY_HOME_GATEWAY_MAC, RELAY_FIXED_LOCATION=true")
    return RelayConfig(bind, int(env.get("RELAY_PORT", DEFAULT_PORT)), home_gateway)


def _run(*command: str) -> str:
    return subprocess.run(
        command, capture_output=True, text=True, check=True, timeout=COMMAND_TIMEOUT_SECONDS
    ).stdout


def gateway_mac() -> Optional[str]:
    """지금 인터넷으로 나가는 공유기의 MAC. 못 읽으면 None"""
    try:
        if platform.system() == "Darwin":
            route = re.search(r"gateway: (\S+)", _run("/sbin/route", "-n", "get", "default"))
            neighbor = _run("/usr/sbin/arp", "-n", route.group(1)) if route else ""
        else:
            route = re.search(r"default via (\S+)", _run("ip", "route", "show", "default"))
            neighbor = _run("ip", "neigh", "show", route.group(1)) if route else ""
    except (OSError, subprocess.SubprocessError):
        logger.warning("[RELAY_GATEWAY_UNREADABLE]", exc_info=True)
        return None
    found = _MAC.search(neighbor)
    return found.group(0) if found else None


def _normalized(mac: str) -> str:
    return ":".join(part.zfill(2) for part in mac.lower().split(":"))


def is_at_home(home_gateway: Optional[str]) -> bool:
    if home_gateway is None:
        return True
    current = gateway_mac()
    return current is not None and _normalized(current) == _normalized(home_gateway)


def is_allowed(host: Optional[str], port: int) -> bool:
    name = (host or "").lower()
    return port == HTTPS_PORT and (name == "wanted.co.kr" or name.endswith(".wanted.co.kr"))


class _RelayServer(ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 128

    def __init__(self, config: RelayConfig):
        super().__init__((config.bind, config.port), _RelayHandler)
        self.home_gateway = config.home_gateway


class _RelayHandler(_ProxyHandler):
    server: _RelayServer

    def _new_allowance(self) -> _Allowance:
        return _Allowance(MAX_CONNECTION_SECONDS, MAX_CONNECTION_BYTES)

    def _connect(self, host, port):
        self.close_connection = True
        if self.command != "CONNECT" or not is_allowed(host, port):
            logger.warning("[RELAY_TARGET_REFUSED]", extra={"host": host, "port": port})
            return None
        if not is_at_home(self.server.home_gateway):
            logger.warning("[RELAY_NOT_AT_HOME]")
            return None
        try:
            return _connect_any(resolve_public(host, port))
        except PrivateAddressError:
            logger.warning("[RELAY_PRIVATE_ADDRESS_REFUSED]", extra={"host": host})
        except OSError:
            logger.warning("[RELAY_CONNECT_FAILED]", extra={"host": host}, exc_info=True)
        return None

    def do_GET(self):
        self.close_connection = True
        if urlsplit(self.path).netloc or self.path != "/health":
            self.send_error(403)
            return
        self.send_response(200 if is_at_home(self.server.home_gateway) else 503)
        self.send_header("Content-Length", "0")
        self.end_headers()


def create_server(config: RelayConfig) -> ThreadingHTTPServer:
    return _RelayServer(config)


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    config = read_config(os.environ)
    logger.info("[RELAY_STARTED]", extra={"port": config.port})
    create_server(config).serve_forever()


if __name__ == "__main__":
    main()
