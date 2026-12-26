# src/crawl/wanted_company_parser.py

from typing import Any, Dict, NamedTuple, Optional, Tuple

from bs4 import BeautifulSoup

from crawl.react_stream import DetailParseError, read_rows, resolve

# 화면에 쓰는 항목. 사라지면 원티드 구조 변경 신호 (2026-12-26 실측)
INFO_KEYS = (
    "name",
    "wantedCompanyId",
    "description",
    "industryName",
    "companyTags",
    "foundedYear",
    "address",
    "link",
)
SUMMARY_KEYS = ("detail", "salary", "employee", "sales")


class WantedCompany(NamedTuple):
    name: str
    # info: 소개·태그·주소, summary: 매출·연봉·사원수와 각각의 출처·기준일
    payload: Dict[str, Any]
    missing_keys: Tuple[str, ...]


def parse_wanted_company(html: str, company_id: int) -> WantedCompany:
    rows = read_rows(BeautifulSoup(html, "html.parser"))
    info = _data_of(_find_query(rows, "companyInfo", str(company_id)), rows)
    if not info or info.get("wantedCompanyId") != company_id or not info.get("name"):
        raise DetailParseError(f"company data not found: {company_id}")

    summary = _summary_of(info, rows, company_id)
    missing = [key for key in INFO_KEYS if key not in info]
    if summary is not None:
        missing += [key for key in SUMMARY_KEYS if key not in summary]
    return WantedCompany(
        info["name"], {"info": info, "summary": summary}, tuple(missing)
    )


def _summary_of(
    info: Dict[str, Any], rows: Dict[str, Any], company_id: int
) -> Optional[Dict[str, Any]]:
    """수치가 원래 없는 회사만 None. 못 찾은 것을 «없음» 으로 저장하면 다시 읽지 않아 영영 비게 된다."""
    if "regNoHash" not in info:
        raise DetailParseError(f"company summary key not found: {company_id}")
    if not info["regNoHash"]:
        return None
    query = _find_query(rows, "companySummary", info["regNoHash"])
    if query is None:
        raise DetailParseError(f"company summary not found: {company_id}")
    return _data_of(query, rows)


def _data_of(query: Optional[Dict[str, Any]], rows: Dict[str, Any]) -> Any:
    return None if query is None else resolve((query.get("state") or {}).get("data"), rows)


def _find_query(rows: Dict[str, Any], name: str, key: str) -> Optional[Dict[str, Any]]:
    stack = list(rows.values())
    while stack:
        node = stack.pop()
        if isinstance(node, dict):
            if node.get("queryKey") == [name, key]:
                return node
            stack.extend(node.values())
        elif isinstance(node, list):
            stack.extend(node)
    return None
