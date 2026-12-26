# src/crawl/nps_client.py
#
# 국민연금 가입 사업장 조회(data.go.kr 3046071). 기능마다 하루 10,000번
#
# 주의: 요청 주소에 인증키가 들어감. 예외와 로그에 주소를 남기지 않음

import json
import re
import time
from typing import Any, Callable, Dict, List, NamedTuple, Optional, Tuple

import requests

_BASE_URL = "https://apis.data.go.kr/B552015/NpsBplcInfoInqireServiceV2"
_FIND = "getBassInfoSearchV2"
_DETAIL = "getDetailInfoSearchV2"
_STATUS = "getPdAcctoSttusInfoSearchV2"

INTERVAL_SECONDS = 0.3
_TIMEOUT_SECONDS = (5, 20)
_PAGE_SIZE = 100
_MAX_PAGES = 5

_OK = "00"
# 폐기, 접근 거부, 일시 정지된 키, 한도 초과, 미등록 키, 기한 만료, 미등록 IP
_STOP_CODES = frozenset({"12", "20", "21", "22", "30", "31", "32"})
_STOP_STATUSES = frozenset({401, 403, 429})
_REASON_CODE = re.compile(r"<returnReasonCode>(\d+)</returnReasonCode>")


class GovApiError(RuntimeError):
    """이번 요청만 실패. 다음 회차에 다시 시도"""


class GovApiStoppedError(RuntimeError):
    """키나 한도 문제라 계속 불러도 모두 실패"""


class GovSchemaChangedError(RuntimeError):
    """쓰는 항목이 응답에서 사라짐"""


class Workplace(NamedTuple):
    # 달마다 다른 번호
    seq: int
    month: str
    name: str
    # 공개되는 앞 6자리
    business_no: str
    address: str
    joined: bool


class WorkplaceSearch(NamedTuple):
    workplaces: List[Workplace]
    # False 면 이름이 흔해 읽지 않음. 일부만 보고 «없음» 이나 «하나뿐» 으로 판정하지 않기 위함
    complete: bool


class NpsMonth(NamedTuple):
    employees: int
    amount: int
    hired: int
    left: int


class NpsClient:
    def __init__(
        self,
        key: str,
        session: Optional[requests.Session] = None,
        sleep: Callable[[float], None] = time.sleep,
    ):
        self._key = key
        self._session = session or requests.Session()
        self._sleep = sleep

    def find_workplaces(self, name: str) -> WorkplaceSearch:
        """이름에 name 이 들어간 사업장. 최근 12달이 달마다 한 건"""
        found: List[Workplace] = []
        total = 0
        for page in range(1, _MAX_PAGES + 1):
            count, items = self._call(_FIND, {"wkplNm": name, "pageNo": page})
            # 뒤쪽이 «0건» 으로 와도 다 읽은 것으로 보지 않게 가장 큰 건수를 기준으로 함
            total = max(total, count)
            if total > _PAGE_SIZE * _MAX_PAGES:
                return WorkplaceSearch([], complete=False)
            found += [_workplace_of(item) for item in items]
            if not items or len(found) >= total:
                break
        if len(found) < total:
            # 일부만 보고 «없음» 이나 «하나뿐» 으로 판정하지 않기 위함
            raise GovApiError(f"{_FIND}: {len(found)} of {total} rows")
        return WorkplaceSearch(found, complete=True)

    def read_month(self, workplace: Workplace) -> Tuple[NpsMonth, Dict[str, Any]]:
        """한 달의 가입자와 고지금액, 사업장 상세."""
        params = {"seq": workplace.seq, "dataCrtYm": workplace.month}
        detail = self._one(
            _DETAIL, params, ("jnngpCnt", "crrmmNtcAmt", "vldtVlKrnNm", "adptDt")
        )
        status = self._one(_STATUS, params, ("nwAcqzrCnt", "lssJnngpCnt"))
        month = NpsMonth(
            employees=int(detail["jnngpCnt"]),
            amount=int(detail["crrmmNtcAmt"]),
            hired=int(status["nwAcqzrCnt"]),
            left=int(status["lssJnngpCnt"]),
        )
        return month, detail

    def _one(
        self, operation: str, params: Dict[str, Any], keys: Tuple[str, ...]
    ) -> Dict[str, Any]:
        _, items = self._call(operation, params)
        if not items:
            raise GovApiError(f"{operation}: empty result")
        return _require(items[0], keys)

    def _call(
        self, operation: str, params: Dict[str, Any]
    ) -> Tuple[int, List[Dict[str, Any]]]:
        self._sleep(INTERVAL_SECONDS)
        response = _read_json(operation, self._get(operation, params)).get("response")
        header, body = (
            (response.get("header"), response.get("body"))
            if isinstance(response, dict)
            else (None, None)
        )
        if not isinstance(header, dict) or "resultCode" not in header:
            raise GovSchemaChangedError(f"{operation}: missing resultCode")
        _check_code(operation, str(header["resultCode"]))
        if not isinstance(body, dict) or body.get("totalCount") is None:
            raise GovSchemaChangedError(f"{operation}: missing totalCount")
        # 결과가 없으면 items 가 빈 문자열, 한 건이면 목록이 아닐 수 있음
        wrapper = body.get("items")
        items = wrapper.get("item") if isinstance(wrapper, dict) else None
        if isinstance(items, dict):
            items = [items]
        return int(body["totalCount"]), items or []

    def _get(self, operation: str, params: Dict[str, Any]) -> str:
        query = {
            "serviceKey": self._key,
            "dataType": "json",
            "pageNo": 1,
            "numOfRows": _PAGE_SIZE,
            **params,
        }
        try:
            response = self._session.get(
                f"{_BASE_URL}/{operation}", params=query, timeout=_TIMEOUT_SECONDS
            )
        except requests.RequestException as exc:
            # 원인 예외의 메시지에 키가 든 주소가 있어 이어 붙이지 않음
            raise GovApiError(f"{operation}: {type(exc).__name__}") from None
        if response.status_code in _STOP_STATUSES:
            raise GovApiStoppedError(f"{operation}: HTTP {response.status_code}")
        if response.status_code != 200:
            raise GovApiError(f"{operation}: HTTP {response.status_code}")
        return response.text


def _read_json(operation: str, text: str) -> Dict[str, Any]:
    try:
        parsed = json.loads(text)
    except ValueError as exc:
        # 키와 한도 오류는 JSON 을 요청해도 XML 로 옴
        reason = _REASON_CODE.search(text)
        if reason:
            _check_code(operation, reason.group(1))
        raise GovApiError(f"{operation}: not JSON") from exc
    if not isinstance(parsed, dict):
        raise GovSchemaChangedError(f"{operation}: not an object")
    return parsed


def _check_code(operation: str, code: str) -> None:
    if code in _STOP_CODES:
        raise GovApiStoppedError(f"{operation}: code {code}")
    if code != _OK:
        raise GovApiError(f"{operation}: code {code}")


def _workplace_of(item: Dict[str, Any]) -> Workplace:
    keys = (
        "seq",
        "dataCrtYm",
        "wkplNm",
        "bzowrRgstNo",
        "wkplRoadNmDtlAddr",
        "wkplJnngStcd",
    )
    _require(item, keys)
    return Workplace(
        seq=int(item["seq"]),
        month=str(item["dataCrtYm"]),
        name=item["wkplNm"] or "",
        business_no=(item["bzowrRgstNo"] or "")[:6],
        address=item["wkplRoadNmDtlAddr"] or "",
        joined=str(item["wkplJnngStcd"]) == "1",
    )


def _require(item: Dict[str, Any], keys: Tuple[str, ...]) -> Dict[str, Any]:
    missing = [key for key in keys if key not in item]
    if missing:
        raise GovSchemaChangedError("missing: " + ", ".join(missing))
    return item
