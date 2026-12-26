# src/crawl/nps_client.py
#
# 국민연금 가입 사업장 조회(data.go.kr 3046071). 기능마다 하루 10,000번

import time
from typing import Any, Callable, Dict, List, NamedTuple, Optional, Tuple

import requests

from crawl.gov_client import DataGoKrClient, GovApiError, require

_SERVICE = "B552015/NpsBplcInfoInqireServiceV2"
_FIND = f"{_SERVICE}/getBassInfoSearchV2"
_DETAIL = f"{_SERVICE}/getDetailInfoSearchV2"
_STATUS = f"{_SERVICE}/getPdAcctoSttusInfoSearchV2"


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
        self._api = DataGoKrClient(key, "dataType", session=session, sleep=sleep)

    def find_workplaces(self, name: str) -> WorkplaceSearch:
        """이름에 name 이 들어간 사업장. 최근 12달이 달마다 한 건"""
        rows = self._api.read_all(_FIND, {"wkplNm": name})
        if rows is None:
            return WorkplaceSearch([], complete=False)
        return WorkplaceSearch([_workplace_of(row) for row in rows], complete=True)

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
        _, items = self._api.call(operation, params)
        if not items:
            raise GovApiError(f"{operation.rsplit('/', 1)[-1]}: empty result")
        return require(items[0], keys)


def _workplace_of(item: Dict[str, Any]) -> Workplace:
    keys = (
        "seq",
        "dataCrtYm",
        "wkplNm",
        "bzowrRgstNo",
        "wkplRoadNmDtlAddr",
        "wkplJnngStcd",
    )
    require(item, keys)
    return Workplace(
        seq=int(item["seq"]),
        month=str(item["dataCrtYm"]),
        name=item["wkplNm"] or "",
        business_no=(item["bzowrRgstNo"] or "")[:6],
        address=item["wkplRoadNmDtlAddr"] or "",
        joined=str(item["wkplJnngStcd"]) == "1",
    )
