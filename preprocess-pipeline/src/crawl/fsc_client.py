# src/crawl/fsc_client.py
#
# 금융위원회 기업기본정보(data.go.kr 15043184)와 기업재무정보(15043459). 기능마다 하루 10,000번

import time
from typing import Callable, List, Optional

import requests

from crawl.gov_client import DataGoKrClient, GovApiError, Row, require

_CORPORATIONS = "1160100/service/GetCorpBasicInfoService_V2/getCorpOutline_V2"
_FINANCES = "1160100/service/GetFinaStatInfoService_V2/getSummFinaStat_V2"

_CORPORATION_KEYS = (
    "crno",
    "corpNm",
    "bzno",
    "lastOpegDt",
    "enpRprFnm",
    "enpBsadr",
    "enpEstbDt",
    "enpEmpeCnt",
    "enpPn1AvgSlryAmt",
    "fssCorpUnqNo",
)
_FINANCE_KEYS = (
    "crno",
    "bizYear",
    "basDt",
    "fnclDcd",
    "curCd",
    "enpSaleAmt",
    "enpBzopPft",
    "enpCrtmNpf",
)


class FscClient:
    def __init__(
        self,
        key: str,
        session: Optional[requests.Session] = None,
        sleep: Callable[[float], None] = time.sleep,
    ):
        self._api = DataGoKrClient(key, "resultType", session=session, sleep=sleep)

    def find_by_name(self, name: str) -> Optional[List[Row]]:
        """이름에 name 이 들어간 법인. 같은 법인도 기간마다 한 줄. 너무 많으면 None."""
        rows = self._api.read_all(_CORPORATIONS, {"corpNm": name})
        return (
            None if rows is None else [require(row, _CORPORATION_KEYS) for row in rows]
        )

    def find_by_number(self, corp_no: str) -> List[Row]:
        rows = self._read(_CORPORATIONS, corp_no)
        return [require(row, _CORPORATION_KEYS) for row in rows]

    def read_finances(self, corp_no: str) -> List[Row]:
        """연도와 연결·별도마다 한 줄. 자료가 없는 법인이면 빈 목록."""
        rows = self._read(_FINANCES, corp_no)
        return [require(row, _FINANCE_KEYS) for row in rows]

    def _read(self, operation: str, corp_no: str) -> List[Row]:
        rows = self._api.read_all(operation, {"crno": corp_no})
        if rows is None:
            raise GovApiError(f"too many rows for one corporation: {operation}")
        # 법인번호 조건이 듣지 않는 날 남의 값을 저장하지 않게 함
        return [row for row in rows if row.get("crno") == corp_no]
