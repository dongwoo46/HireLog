# src/crawl/fsc_lookup.py
#
# 국민연금에서 확인한 회사와 같은 법인의 기본정보와 재무

from datetime import date
from typing import Any, Dict, List, Optional, Tuple

from crawl.fsc_client import FscClient
from crawl.gov_client import GovApiError, Row
from crawl.gov_repository import SOURCE_FSC, SOURCE_NPS, GovTarget, Lookup
from crawl.nps_match import normalize_name, search_names

# 국민연금이 공개하는 사업자번호 자릿수
_PUBLIC_DIGITS = 6


def lookup_corporation(client: FscClient, target: GovTarget, _today: date) -> Lookup:
    """이름이 정확히 같고 사업자번호 앞 6자리도 같은 법인이 하나일 때만 저장한다."""
    number = target.payloads[SOURCE_NPS]["match"]["business_no"] or ""
    stored = target.payloads.get(SOURCE_FSC)
    if stored is not None:
        return _refresh(client, stored, number)
    reason = "NAME_NOT_FOUND"
    for name in search_names(target.name):
        found = _match_name(client, name, number)
        if found.payload is not None or found.reason == "SEVERAL_MATCHED":
            return found
        # 괄호 앞 이름에서 난 이유를 남김
        if reason == "NAME_NOT_FOUND" and found.reason:
            reason = found.reason
    return Lookup(reason=reason)


def _match_name(client: FscClient, name: str, number: str) -> Lookup:
    found = client.find_by_name(name)
    if found is None:
        return Lookup(reason="TOO_MANY_CORPORATIONS")
    named = [row for row in found if _has_name(row, name)]
    if not named:
        return Lookup(reason="NAME_NOT_FOUND")
    corp_nos = {
        row["crno"] for row in named if row["crno"] and _has_number(row, number)
    }
    if not corp_nos:
        return Lookup(reason="NO_EVIDENCE")
    if len(corp_nos) > 1:
        return Lookup(reason="SEVERAL_MATCHED")
    corp_no = corp_nos.pop()
    # 그 사이 이름이 바뀐 줄까지 봐야 가장 최근 줄을 고를 수 있음
    rows = [*client.find_by_number(corp_no), *named]
    return _read(client, _latest([row for row in rows if row["crno"] == corp_no]), [])


def _has_name(row: Row, name: str) -> bool:
    return normalize_name(row["corpNm"] or "") == normalize_name(name)


def _has_number(row: Row, number: str) -> bool:
    return len(number) == _PUBLIC_DIGITS and (row["bzno"] or "").startswith(number)


def _latest(rows: List[Row]) -> Row:
    """같은 법인이 공개 기간마다 한 줄씩 옴. 가장 나중까지 공개된 줄. 같으면 앞의 줄."""
    return max(rows, key=lambda row: row["lastOpegDt"] or "")


def _refresh(client: FscClient, stored: Dict[str, Any], number: str) -> Lookup:
    """한 번 확인한 회사는 이름이 바뀌어도 같은 법인번호로 이어 간다."""
    rows = [
        *client.find_by_number(stored["corporation"]["crno"]),
        stored["corporation"],
    ]
    # 사업자번호가 바뀐 법인은 옛 번호의 줄이 함께 옴
    if not any(_has_number(row, number) for row in rows):
        raise GovApiError("stored corporation has another business number")
    corporation = _fill(_latest(rows), stored["corporation"])
    # 공개일은 날마다 바뀜. 새로 확인한 회사로 세면 «확인한 곳이 없음» 장애가 가려짐
    return _read(client, corporation, stored["finances"])._replace(unchanged=True)


def _read(client: FscClient, corporation: Row, old_finances: List[Row]) -> Lookup:
    # 응답에서 빠진 옛 결산도 남김
    finances = {_finance_key(row): row for row in old_finances}
    for row in client.read_finances(corporation["crno"]):
        key = _finance_key(row)
        finances[key] = _merge_finance(row, finances.get(key))
    return Lookup(
        {
            "corporation": corporation,
            "finances": [finances[key] for key in sorted(finances, reverse=True)],
        }
    )


def _merge_finance(row: Row, old: Optional[Row]) -> Row:
    if old is None:
        return row
    # 통화를 모르는 줄은 금액의 뜻도 모름
    if not row["curCd"]:
        return old
    # 다른 통화의 금액을 섞지 않음
    return _fill(row, old) if row["curCd"] == old["curCd"] else row


def _fill(row: Row, old: Row) -> Row:
    """비어서 온 값만 앞서 모은 값으로 채운다."""
    return {**row, **{key: old[key] for key in old if row.get(key) in (None, "")}}


def _finance_key(row: Row) -> Tuple[str, str, str]:
    """결산월을 바꾼 해는 한 해에 결산이 둘"""
    return str(row["bizYear"]), str(row["basDt"] or ""), str(row["fnclDcd"])
