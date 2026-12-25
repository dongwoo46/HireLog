# src/crawl/list_pages.py
#
# 목록의 추가 로딩 요청을 지켜보고, 카드가 더 안 늘 때 정말 끝인지 덜 읽었는지 판정

from enum import Enum
from typing import Dict, Optional
from urllib.parse import parse_qs, urlparse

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
    """쪽(offset)별 마지막 응답 결과. 응답을 기다리는 쪽은 False."""

    def __init__(self) -> None:
        self._loaded: Dict[str, bool] = {}

    def watch(self, page) -> None:
        page.on("request", lambda request: self.record(request.url, False))
        page.on("response", lambda response: self.record(response.url, response.ok))
        page.on("requestfailed", lambda request: self.record(request.url, False))

    def record(self, url: str, loaded: bool) -> None:
        offset = _offset_of(url)
        if offset is not None:
            self._loaded[offset] = loaded

    def end_without_growth(self, card_count: int) -> ListEnd:
        if self._loaded:
            finished = all(self._loaded.values())
        else:
            finished = card_count < PAGE_SIZE
        return ListEnd.LAST_PAGE if finished else ListEnd.STALLED


def _offset_of(url: str) -> Optional[str]:
    # 통계 요청(capi.wanted.co.kr)은 평소에도 실패하므로 목록 요청만 봄
    parsed = urlparse(url)
    if parsed.hostname != _LIST_HOST or not parsed.path.startswith("/api/"):
        return None
    return parse_qs(parsed.query).get("offset", [None])[0]
