# src/crawl/dart_client.py
#
# 금융감독원 OpenDART 의 기업개황, 사업보고서의 주요계정과 직원 현황. 키마다 하루 20,000번쯤
#
# 주의: 요청 주소에 인증키가 들어감. 예외와 로그에 주소를 남기지 않음

import time
from typing import Callable, List, Optional, Tuple

import requests

from crawl.gov_client import (
    INTERVAL_SECONDS,
    GovApiError,
    GovApiStoppedError,
    GovSchemaChangedError,
    Row,
    fetch_text,
    read_json,
    require,
)

_BASE_URL = "https://opendart.fss.or.kr/api"
_ANNUAL_REPORT = "11011"

_OK = "000"
_NO_DATA = "013"
# 미등록 키, 중지된 키, 막힌 IP, 한도 초과, 시스템 점검, 기한이 지난 키
_STOP_CODES = frozenset({"010", "011", "012", "020", "800", "901"})

_COMPANY_KEYS = (
    "corp_code",
    "corp_name",
    "stock_code",
    "corp_cls",
    "jurir_no",
    "bizr_no",
)
_FINANCE_KEYS = (
    "corp_code",
    "fs_div",
    "sj_div",
    "account_nm",
    "thstrm_dt",
    "thstrm_amount",
    "currency",
)
_EMPLOYEE_KEYS = ("corp_code", "fo_bbm", "sexdstn", "sm", "jan_salary_am", "stlm_dt")


class DartClient:
    def __init__(
        self,
        key: str,
        session: Optional[requests.Session] = None,
        sleep: Callable[[float], None] = time.sleep,
    ):
        self._key = key
        self._session = session or requests.Session()
        self._sleep = sleep

    def read_company(self, corp_code: str) -> Row:
        """기업개황. 없는 번호면 빈 값."""
        found = self._call("company", {"corp_code": corp_code})
        return require(found, _COMPANY_KEYS) if found else {}

    def read_finances(self, corp_code: str, year: int) -> List[Row]:
        """그해 사업보고서의 주요계정. 한 줄에 3년치. 보고서가 없으면 빈 목록."""
        return self._read_report("fnlttSinglAcnt", corp_code, year, _FINANCE_KEYS)

    def read_employees(self, corp_code: str, year: int) -> List[Row]:
        """부문과 성별마다 한 줄. 보고서가 없으면 빈 목록."""
        return self._read_report("empSttus", corp_code, year, _EMPLOYEE_KEYS)

    def _read_report(
        self, name: str, corp_code: str, year: int, keys: Tuple[str, ...]
    ) -> List[Row]:
        found = self._call(
            name,
            {
                "corp_code": corp_code,
                "bsns_year": str(year),
                "reprt_code": _ANNUAL_REPORT,
            },
        )
        if not found:
            return []
        rows = found.get("list")
        if not isinstance(rows, list):
            raise GovSchemaChangedError(f"{name}: missing list")
        for row in rows:
            require(row, keys)
            # 버리면 «보고서 없음» 으로 보여 실패로 남김
            if row["corp_code"] != corp_code:
                raise GovApiError(f"{name}: row of another company")
        return rows

    def _call(self, name: str, params: Row) -> Row:
        """자료가 없으면 빈 값."""
        self._sleep(INTERVAL_SECONDS)
        query = {"crtfc_key": self._key, **params}
        text = fetch_text(self._session, name, f"{_BASE_URL}/{name}.json", query)
        found = read_json(name, text)
        if "status" not in found:
            raise GovSchemaChangedError(f"{name}: missing status")
        status = str(found["status"])
        if status == _NO_DATA:
            return {}
        if status in _STOP_CODES:
            raise GovApiStoppedError(f"{name}: status {status}")
        if status != _OK:
            raise GovApiError(f"{name}: status {status}")
        return found
