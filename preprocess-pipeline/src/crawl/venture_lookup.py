# src/crawl/venture_lookup.py
#
# 벤처기업명단에서 찾은 벤처 확인 유형과 유효 기간. 명단에는 사업자번호가 없음

import re
from datetime import date
from typing import Any, Dict, FrozenSet, List, Tuple

from crawl.company_repository import SOURCE_WANTED
from crawl.gov_client import Row
from crawl.gov_repository import (
    SOURCE_CHOSEN,
    SOURCE_FSC,
    SOURCE_NPS,
    SOURCE_VENTURE,
    GovTarget,
    Lookup,
    names_to_search,
)
from crawl.nps_match import clues_of, is_same_district
from crawl.venture_client import VentureClient

NOT_LISTED = "NOT_LISTED"
# 같은 회사로 본 근거. 화면에도 나감
DISTRICT = "DISTRICT"
REPRESENTATIVE = "REPRESENTATIVE"
EVIDENCE = (DISTRICT, REPRESENTATIVE)

_Payloads = Dict[str, Dict[str, Any]]
_NAME_SEPARATOR = re.compile(r"[\s,/·]+")
# «공동대표 김가나» 의 «공» 을 성으로 읽지 않기 위함
_TITLE = re.compile(r"(?:공동|각자)?\s*대표(?:이사|자)?")
_HANGUL = re.compile(r"[가-힣]")


def lookup_certificate(
    client: VentureClient, target: GovTarget, _today: date
) -> Lookup:
    """이름과 시군구가 같은 회사가 하나일 때만 저장. 대표자의 성이 다르면 다른 회사"""
    found = _match(client, target)
    stored = target.payloads.get(SOURCE_VENTURE)
    if stored is None:
        return found
    if _is_other_company(stored, target.payloads):
        return found if found.payload else found._replace(withdrawn=True)
    if found.payload is None:
        # 이사했거나 새 명단에서 빠짐. 앞서 확인한 기록은 남김
        return Lookup(stored, unchanged=True)
    return _merge(stored, found.payload)


def _match(client: VentureClient, target: GovTarget) -> Lookup:
    reason = NOT_LISTED
    for name in names_to_search(target):
        rows = client.find_by_name(name)
        if not rows:
            continue
        companies = _same_companies(rows, target.payloads)
        if len(companies) > 1:
            return Lookup(reason="SEVERAL_MATCHED")
        if companies:
            return Lookup(
                {
                    "listed_on": client.listed_on(),
                    "evidence": _evidence_of(companies[0], target.payloads),
                    "certificates": companies[0],
                }
            )
        reason = "NO_EVIDENCE"
    return Lookup(reason=reason)


def _same_companies(rows: List[Row], payloads: _Payloads) -> List[List[Row]]:
    """같은 회사로 볼 줄. 대표자와 업종까지 같은 줄은 한 회사의 옛 확인서와 새 확인서"""
    addresses = _addresses_of(payloads)
    owners = _surnames(_representatives_of(payloads))
    companies: Dict[Tuple[str, str], List[Row]] = {}
    for row in sorted(rows, key=lambda row: row["벤처유효시작일"], reverse=True):
        listed = _surnames(row["대표자명(익명)"])
        # 명단의 주소는 시군구까지만 있어 대표자의 성을 함께 봄
        if listed and owners and not listed & owners:
            continue
        if any(is_same_district(row["주소"], own) for own in addresses):
            key = (row["대표자명(익명)"], row["업종명(11차)"])
            companies.setdefault(key, []).append(row)
    return list(companies.values())


def _evidence_of(certificates: List[Row], payloads: _Payloads) -> List[str]:
    owners = _surnames(_representatives_of(payloads))
    return [DISTRICT, REPRESENTATIVE] if owners & _listed(certificates) else [DISTRICT]


def _is_other_company(stored: Dict[str, Any], payloads: _Payloads) -> bool:
    """대표자를 모를 때 지역만으로 저장한 값이 지금 아는 대표자와 어긋남. 대표자까지 맞았던 회사는 대표가 바뀐 것"""
    owners = _surnames(_representatives_of(payloads))
    listed = _listed(stored["certificates"])
    checked = REPRESENTATIVE in stored["evidence"]
    return not checked and bool(listed and owners) and not listed & owners


def _listed(certificates: List[Row]) -> FrozenSet[str]:
    return _surnames(",".join(row["대표자명(익명)"] for row in certificates))


def _addresses_of(payloads: _Payloads) -> List[str]:
    """이미 같은 회사로 확인한 출처의 주소. 본사와 사무실이 다를 수 있어 모두 봄"""
    workplace = payloads.get(SOURCE_NPS, {}).get("workplace") or {}
    corporation = payloads.get(SOURCE_FSC, {}).get("corporation") or {}
    chosen = payloads.get(SOURCE_CHOSEN, {})
    others = (
        chosen.get("address"),
        workplace.get("address"),
        corporation.get("enpBsadr"),
    )
    return [
        *clues_of(payloads.get(SOURCE_WANTED, {})).addresses,
        *(address for address in others if address),
    ]


def _representatives_of(payloads: _Payloads) -> str:
    detail = (payloads.get(SOURCE_WANTED, {}).get("summary") or {}).get("detail") or {}
    corporation = payloads.get(SOURCE_FSC, {}).get("corporation") or {}
    names = (detail.get("ownerName"), corporation.get("enpRprFnm"))
    return ",".join(name for name in names if name)


def _surnames(names: str) -> FrozenSet[str]:
    """예: «최**,홍**» → 최, 홍. 영문 이름은 한글 이름과 견줄 수 없어 뺌"""
    words = _NAME_SEPARATOR.split(_TITLE.sub("", names))
    return frozenset(word[0] for word in words if _HANGUL.match(word))


def _merge(stored: Dict[str, Any], found: Dict[str, Any]) -> Lookup:
    """새로 찾은 확인서로 바꾸고 명단에서 빠진 지난 확인서는 그대로 둠"""
    checked = [
        item for item in EVIDENCE if item in stored["evidence"] + found["evidence"]
    ]
    both_checked = REPRESENTATIVE in stored["evidence"] and (
        REPRESENTATIVE in found["evidence"]
    )
    if not both_checked and not _has_same_owner(stored, found):
        if REPRESENTATIVE in found["evidence"]:
            # 앞의 값은 지역만 맞았음. 같은 회사인지 모르므로 합치지 않고 바꿈
            return Lookup(found)
        # 대표자를 몰라 대표가 바뀐 것인지 다른 회사인지 가릴 수 없음
        return Lookup(stored, unchanged=True)
    listed = {_certificate_key(row) for row in found["certificates"]}
    known = {_certificate_key(row) for row in stored["certificates"]}
    past = [
        row for row in stored["certificates"] if _certificate_key(row) not in listed
    ]
    return Lookup(
        {**found, "evidence": checked, "certificates": [*found["certificates"], *past]},
        unchanged=listed <= known,
    )


def _has_same_owner(stored: Dict[str, Any], found: Dict[str, Any]) -> bool:
    """영문 이름은 성을 뽑지 않으므로 적힌 글자 그대로도 견줌"""
    old, new = stored["certificates"], found["certificates"]
    written = {row["대표자명(익명)"] for row in old} & {
        row["대표자명(익명)"] for row in new
    }
    return bool(written or _listed(old) & _listed(new))


def _certificate_key(row: Row) -> Tuple[str, str]:
    return row["벤처확인유형"], row["벤처유효시작일"]
