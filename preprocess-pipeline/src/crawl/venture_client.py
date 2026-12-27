# src/crawl/venture_client.py
#
# 중소벤처기업부 벤처기업명단(data.go.kr 15084581). 인증키 없이 받는 CSV 하나이고 1년에 한 번 갱신

import csv
import io
import re
from typing import Any, Dict, List, NamedTuple, Optional

import requests

from crawl.gov_client import (
    GovApiError,
    GovApiStoppedError,
    GovSchemaChangedError,
    Row,
    fetch_text,
    read_json,
    require,
)
from crawl.nps_match import normalize_name

_DATASET = "15084581"
_SITE = "https://www.data.go.kr"
_PAGE_URL = f"{_SITE}/data/{_DATASET}/fileData.do"
_FILE_INFO_URL = f"{_SITE}/tcs/dss/selectFileDataDownload.do"
_DOWNLOAD_URL = f"{_SITE}/cmm/cmm/fileDownload.do"

_DETAIL_ID = re.compile(r'name="publicDataDetailPk"\s+value="([^"]+)"')
# 예: 중소벤처기업부_벤처기업명단_20260521
_LISTED_ON = re.compile(r"_(\d{4})(\d{2})(\d{2})$")
_BOM = "\ufeff"
# 지금은 이름이 줄 수의 96%. 절반도 안 되면 이름을 가린 명단이라 모두 «명단에 없음» 이 됨
_MIN_NAME_SHARE = 2
_COLUMNS = (
    "업체명",
    "대표자명(익명)",
    "벤처확인유형",
    "주소",
    "업종명(11차)",
    "주생산품",
    "벤처유효시작일",
    "벤처유효종료일",
    "벤처확인기관",
)


class _VentureList(NamedTuple):
    listed_on: str
    # 법인 표시를 뺀 이름마다
    rows: Dict[str, List[Row]]


class VentureClient:
    def __init__(self, session: Optional[requests.Session] = None):
        self._session = session or requests.Session()
        self._list: Optional[_VentureList] = None
        # 바뀐 구조. 같은 파일을 회사마다 다시 받지 않게 기억
        self._changed: Optional[str] = None

    def listed_on(self) -> str:
        """명단의 기준일. 예: 2026-05-21"""
        return self._load().listed_on

    def find_by_name(self, name: str) -> List[Row]:
        """법인 표시와 띄어쓰기를 빼고 이름이 같은 줄."""
        return self._load().rows.get(normalize_name(name), [])

    def _load(self) -> _VentureList:
        if self._changed:
            raise GovSchemaChangedError(self._changed)
        if self._list is None:
            try:
                self._list = self._download()
            except GovSchemaChangedError as exc:
                self._changed = str(exc)
                raise
            except GovApiError as exc:
                # 파일 하나라 다음 회사도 같은 까닭으로 실패. 회사마다 다시 받지 않게 회차를 멈춤
                raise GovApiStoppedError(str(exc)) from exc
        return self._list

    def _download(self) -> _VentureList:
        # 명단이 갱신되면 파일 번호가 바뀌어 회차마다 새로 얻음
        detail_id = _DETAIL_ID.search(self._get("fileData", _PAGE_URL, {}))
        if not detail_id:
            raise GovSchemaChangedError("fileData: missing publicDataDetailPk")
        query = {"publicDataPk": _DATASET, "publicDataDetailPk": detail_id.group(1)}
        info = read_json("fileInfo", self._get("fileInfo", _FILE_INFO_URL, query))
        require(info, ("atchFileId", "fileDetailSn", "fileDataRegistVO"))
        registered = require(info["fileDataRegistVO"], ("atchFileCo", "dataNm"))
        listed_on = _LISTED_ON.search(str(registered["dataNm"]))
        if not listed_on:
            raise GovSchemaChangedError("fileInfo: no date in dataNm")
        if not str(registered["atchFileCo"]).isdecimal():
            raise GovSchemaChangedError("fileInfo: atchFileCo is not a number")
        text = self._get(
            "fileDownload",
            _DOWNLOAD_URL,
            {"atchFileId": info["atchFileId"], "fileDetailSn": info["fileDetailSn"]},
        )
        try:
            rows = _read_rows(text, int(registered["atchFileCo"]))
        except csv.Error as exc:
            raise GovSchemaChangedError(f"fileDownload: not CSV ({exc})") from exc
        return _VentureList("-".join(listed_on.groups()), rows)

    def _get(self, name: str, url: str, query: Dict[str, Any]) -> str:
        return fetch_text(self._session, name, url, query)


def _read_rows(text: str, expected: int) -> Dict[str, List[Row]]:
    lines = csv.reader(io.StringIO(text.removeprefix(_BOM)))
    header = next(lines, [])
    require(dict.fromkeys(header), _COLUMNS)
    rows: Dict[str, List[Row]] = {}
    count = 0
    for line in lines:
        if len(line) != len(header):
            raise GovSchemaChangedError("fileDownload: columns do not fit the header")
        row = dict(zip(header, line))
        rows.setdefault(normalize_name(row["업체명"]), []).append(row)
        count += 1
    if not count or count < expected:
        # 덜 받은 명단으로 «명단에 없음» 을 저장하지 않기 위함
        raise GovApiError(f"fileDownload: {count} of {expected} rows")
    if len(rows) * _MIN_NAME_SHARE < count:
        raise GovSchemaChangedError(f"fileDownload: only {len(rows)} 업체명 values")
    return rows
