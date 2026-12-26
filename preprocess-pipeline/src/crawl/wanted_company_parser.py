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
    info = _query_data(rows, "companyInfo")
    if not info or info.get("wantedCompanyId") != company_id or not info.get("name"):
        raise DetailParseError(f"company data not found: {company_id}")

    summary = _query_data(rows, "companySummary")
    missing = [key for key in INFO_KEYS if key not in info]
    if summary is not None:
        missing += [key for key in SUMMARY_KEYS if key not in summary]
    return WantedCompany(
        info["name"], {"info": info, "summary": summary}, tuple(missing)
    )


def _query_data(rows: Dict[str, Any], name: str) -> Optional[Dict[str, Any]]:
    stack = list(rows.values())
    while stack:
        node = stack.pop()
        if isinstance(node, dict):
            key = node.get("queryKey")
            if isinstance(key, list) and key[:1] == [name]:
                return resolve((node.get("state") or {}).get("data"), rows)
            stack.extend(node.values())
        elif isinstance(node, list):
            stack.extend(node)
    return None
