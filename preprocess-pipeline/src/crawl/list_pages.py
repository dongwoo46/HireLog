# src/crawl/list_pages.py
#
# 목록의 추가 로딩 요청을 지켜보고, 카드가 더 안 늘 때 정말 끝인지 덜 읽었는지 판정

import logging
from enum import Enum
from typing import Any, Dict, Optional
from urllib.parse import parse_qs, urlparse

from playwright.sync_api import Error as PlaywrightError

logger = logging.getLogger(__name__)

# 원티드가 한 번에 불러오는 공고 수. 첫 화면이 이보다 적으면 다음 쪽을 요청하지 않음
# (실측 2026-12-26: 17건 목록은 요청 없음, 개발 목록은 /api/chaos/navigation/v1/results?limit=20&offset=N)
PAGE_SIZE = 20
_LIST_HOST = "www.wanted.co.kr"


class ListEnd(str, Enum):
    CAUGHT_UP = "CAUGHT_UP"
    LAST_PAGE = "LAST_PAGE"
    # 다음 쪽을 못 받았는데 카드가 안 늚
    STALLED = "STALLED"
    SCROLL_CAP = "SCROLL_CAP"


class ListPages:
    """쪽(offset)별 마지막 응답. 응답을 기다리거나 못 받은 쪽은 None."""

    def __init__(self) -> None:
        self._responses: Dict[int, Optional[Any]] = {}

    def watch(self, page) -> None:
        page.on("request", lambda request: self.record(request.url, None))
        page.on("response", lambda response: self.record(response.url, response))
        page.on("requestfailed", lambda request: self.record(request.url, None))

    def record(self, url: str, response: Optional[Any]) -> None:
        offset = _offset_of(url)
        if offset is not None:
            self._responses[offset] = response

    def end_without_growth(self, card_count: int) -> ListEnd:
        if not self._responses:
            finished = card_count < PAGE_SIZE
        else:
            all_received = all(r is not None and r.ok for r in self._responses.values())
            finished = all_received and _is_last_page(self._responses[max(self._responses)])
        return ListEnd.LAST_PAGE if finished else ListEnd.STALLED


def _is_last_page(response: Any) -> bool:
    """마지막 쪽만 links.next 가 null (실측 2026-12-26: 336건 목록의 offset=320)."""
    try:
        return response.json()["links"]["next"] is None
    except (PlaywrightError, ValueError, LookupError, TypeError):
        # 읽을 수 없으면 덜 읽은 것으로 보고 장애로 알림. 끝으로 보면 나머지 공고를 조용히 잃음
        logger.warning("[CRAWL_WANTED_LIST_LINKS_UNREADABLE]", exc_info=True)
        return False


def _offset_of(url: str) -> Optional[int]:
    # 통계 요청(capi.wanted.co.kr)은 평소에도 실패하므로 목록 요청만 봄
    parsed = urlparse(url)
    if parsed.hostname != _LIST_HOST or not parsed.path.startswith("/api/"):
        return None
    offset = parse_qs(parsed.query).get("offset", [""])[0]
    return int(offset) if offset.isdecimal() else None
