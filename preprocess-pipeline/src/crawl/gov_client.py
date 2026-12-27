# src/crawl/gov_client.py
#
# 공공데이터포털(apis.data.go.kr) 조회. 국민연금과 금융위가 함께 씀. 요청과 오류는 OpenDART 도 씀
#
# 주의: 요청 주소에 인증키가 들어감. 예외와 로그에 주소를 남기지 않음

import json
import re
import time
from typing import Any, Callable, Dict, List, Optional, Tuple

import requests

_BASE_URL = "https://apis.data.go.kr"
INTERVAL_SECONDS = 0.3
_TIMEOUT_SECONDS = (5, 20)
_PAGE_SIZE = 100
_MAX_PAGES = 5

_OK = "00"
# 폐기, 접근 거부, 일시 정지된 키, 한도 초과, 차단된 IP, 미등록 키, 기한 만료, 미등록 IP
_STOP_CODES = frozenset({"12", "20", "21", "22", "29", "30", "31", "32"})
_STOP_STATUSES = frozenset({401, 403, 429})
_REASON_CODE = re.compile(r"<returnReasonCode>(\d+)</returnReasonCode>")

Row = Dict[str, Any]


class GovApiError(RuntimeError):
    """이번 요청만 실패. 다음 회차에 다시 시도"""


class GovApiStoppedError(RuntimeError):
    """키나 한도 문제, 또는 모든 회사가 쓰는 파일을 못 받아 계속 불러도 모두 실패"""


class GovSchemaChangedError(RuntimeError):
    """쓰는 항목이 응답에서 사라짐"""


class DataGoKrClient:
    def __init__(
        self,
        key: str,
        # JSON 을 고르는 요청 항목. 기관마다 다름(dataType, resultType)
        format_param: str,
        session: Optional[requests.Session] = None,
        sleep: Callable[[float], None] = time.sleep,
    ):
        self._key = key
        self._format_param = format_param
        self._session = session or requests.Session()
        self._sleep = sleep

    def read_all(self, operation: str, params: Row) -> Optional[List[Row]]:
        """모든 쪽의 줄. 너무 많아 다 읽지 않으면 None."""
        found: List[Row] = []
        total = 0
        for page in range(1, _MAX_PAGES + 1):
            count, items = self.call(operation, {**params, "pageNo": page})
            # 뒤쪽이 «0건» 으로 와도 다 읽은 것으로 보지 않게 가장 큰 건수를 기준으로 함
            total = max(total, count)
            if total > _PAGE_SIZE * _MAX_PAGES:
                return None
            found += items
            if not items or len(found) >= total:
                break
        if len(found) < total:
            # 일부만 보고 «없음» 이나 «하나뿐» 으로 판정하지 않기 위함
            raise GovApiError(f"{_name(operation)}: {len(found)} of {total} rows")
        return found

    def call(self, operation: str, params: Row) -> Tuple[int, List[Row]]:
        """전체 건수와 이 쪽의 줄. operation 은 서비스 이름까지 든 경로."""
        self._sleep(INTERVAL_SECONDS)
        name = _name(operation)
        response = read_json(name, self._get(operation, params)).get("response")
        header, body = (
            (response.get("header"), response.get("body"))
            if isinstance(response, dict)
            else (None, None)
        )
        if not isinstance(header, dict) or "resultCode" not in header:
            raise GovSchemaChangedError(f"{name}: missing resultCode")
        _check_code(name, str(header["resultCode"]))
        if not isinstance(body, dict) or body.get("totalCount") is None:
            raise GovSchemaChangedError(f"{name}: missing totalCount")
        # 결과가 없으면 items 가 빈 문자열, 한 건이면 목록이 아닐 수 있음
        wrapper = body.get("items")
        items = wrapper.get("item") if isinstance(wrapper, dict) else None
        if isinstance(items, dict):
            items = [items]
        return int(body["totalCount"]), items or []

    def _get(self, operation: str, params: Row) -> str:
        query = {
            "serviceKey": self._key,
            self._format_param: "json",
            "pageNo": 1,
            "numOfRows": _PAGE_SIZE,
            **params,
        }
        url = f"{_BASE_URL}/{operation}"
        return fetch_text(self._session, _name(operation), url, query)


def fetch_text(session: requests.Session, name: str, url: str, query: Row) -> str:
    try:
        response = session.get(url, params=query, timeout=_TIMEOUT_SECONDS)
    except requests.RequestException as exc:
        # 원인 예외의 메시지에 키가 든 주소가 있어 이어 붙이지 않음
        raise GovApiError(f"{name}: {type(exc).__name__}") from None
    if response.status_code in _STOP_STATUSES:
        raise GovApiStoppedError(f"{name}: HTTP {response.status_code}")
    if response.status_code != 200:
        raise GovApiError(f"{name}: HTTP {response.status_code}")
    return response.text


def require(item: Row, keys: Tuple[str, ...]) -> Row:
    missing = [key for key in keys if key not in item]
    if missing:
        raise GovSchemaChangedError("missing: " + ", ".join(missing))
    return item


def _name(operation: str) -> str:
    return operation.rsplit("/", 1)[-1]


def read_json(name: str, text: str) -> Row:
    try:
        parsed = json.loads(text)
    except ValueError as exc:
        # 키와 한도 오류는 JSON 을 요청해도 XML 로 옴
        reason = _REASON_CODE.search(text)
        if reason:
            _check_code(name, reason.group(1))
        raise GovApiError(f"{name}: not JSON") from exc
    if not isinstance(parsed, dict):
        raise GovSchemaChangedError(f"{name}: not an object")
    return parsed


def _check_code(name: str, code: str) -> None:
    if code in _STOP_CODES:
        raise GovApiStoppedError(f"{name}: code {code}")
    if code != _OK:
        raise GovApiError(f"{name}: code {code}")
