# src/crawl/fsc_lookup.py
#
# 국민연금에서 확인한 회사와 같은 법인의 기본정보와 재무

from datetime import date
from typing import Any, Dict, List

from crawl.fsc_client import FscClient
from crawl.gov_client import Row
from crawl.gov_repository import SOURCE_FSC, SOURCE_NPS, GovTarget, Lookup
from crawl.nps_match import normalize_name, search_names


def lookup_corporation(client: FscClient, target: GovTarget, _today: date) -> Lookup:
    """이름이 정확히 같고 사업자번호 앞 6자리도 같은 법인이 하나일 때만 저장한다."""
    stored = target.payloads.get(SOURCE_FSC)
    if stored is not None:
        return _refresh(client, stored)
    number = target.payloads[SOURCE_NPS]["match"]["business_no"]
    reason = "NAME_NOT_FOUND"
    for name in search_names(target.name):
        found = client.find_by_name(name)
        if found is None:
            reason = "TOO_MANY_CORPORATIONS"
            continue
        named = [row for row in found if _has_name(row, name)]
        same = [row for row in named if row["crno"] and _number(row).startswith(number)]
        corp_nos = {row["crno"] for row in same}
        if len(corp_nos) > 1:
            return Lookup(reason="SEVERAL_MATCHED")
        if same:
            return _read(client, _latest(same), [])
        if named:
            reason = "NO_EVIDENCE"
    return Lookup(reason=reason)


def _has_name(row: Row, name: str) -> bool:
    return normalize_name(row["corpNm"] or "") == normalize_name(name)


def _number(row: Row) -> str:
    return row["bzno"] or ""


def _latest(rows: List[Row]) -> Row:
    """같은 법인이 공개 기간마다 한 줄씩 옴. 가장 나중까지 공개된 줄."""
    return max(rows, key=lambda row: row["lastOpegDt"] or "")


def _refresh(client: FscClient, stored: Dict[str, Any]) -> Lookup:
    """한 번 확인한 회사는 이름이 바뀌어도 같은 법인번호로 이어 간다."""
    rows = client.find_by_number(stored["corporation"]["crno"])
    corporation = _latest(rows) if rows else stored["corporation"]
    found = _read(client, corporation, stored["finances"])
    # 자료에서 사라졌으면 앞서 모은 값만 남김
    return found._replace(unchanged=not rows)


def _read(client: FscClient, corporation: Row, old_finances: List[Row]) -> Lookup:
    # 응답에서 빠진 옛 연도도 남김
    finances = {_finance_key(row): row for row in old_finances}
    rows = client.read_finances(corporation["crno"])
    for row in sorted(rows, key=lambda row: row["basDt"] or ""):
        finances[_finance_key(row)] = row
    return Lookup(
        {
            "corporation": corporation,
            "finances": [finances[key] for key in sorted(finances, reverse=True)],
        }
    )


def _finance_key(row: Row) -> tuple:
    return str(row["bizYear"]), str(row["fnclDcd"])
