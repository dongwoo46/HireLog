# src/crawl/relay_client.py
#
# 원티드 접속을 내보낼 집 중계기 선택
#
# 환경변수:
#   CRAWL_RELAYS  선택. 먼저 쓸 순서대로 주소:포트를 쉼표로 적음. 비우면 서버에서 직접 접속

import http.client
import logging
import os
import urllib.error
import urllib.request
from typing import Optional

logger = logging.getLogger("crawl.relay_client")

HEALTH_TIMEOUT_SECONDS = 5
# 서버의 HTTP_PROXY 설정을 타지 않게 함
_opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


class RelayUnavailableError(RuntimeError):
    """쓸 수 있는 집 중계기가 없음"""


def _is_ready(relay: str) -> bool:
    """켜져 있고 집에 있는 기기만 200 을 줌"""
    try:
        with _opener.open(f"http://{relay}/health", timeout=HEALTH_TIMEOUT_SECONDS):
            return True
    except (OSError, http.client.HTTPException):
        logger.warning("[CRAWL_RELAY_NOT_READY]", extra={"relay": relay}, exc_info=True)
        return False


def pick_relay() -> Optional[str]:
    """
    먼저 준비된 중계기의 주소. 설정이 없으면 None.

    모두 안 되면 서버에서 직접 접속하지 않고 실패한다. 원티드가 서버 IP 를 거부함(2026-12-26 403)
    """
    configured = os.environ.get("CRAWL_RELAYS", "")
    if not configured.strip():
        return None
    relays = [part.strip() for part in configured.split(",") if part.strip()]
    for relay in relays:
        if _is_ready(relay):
            return f"http://{relay}"
    raise RelayUnavailableError(f"{len(relays)} relays not ready")
