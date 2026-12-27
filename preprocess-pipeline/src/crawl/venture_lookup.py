# src/crawl/venture_lookup.py
#
# 벤처기업명단에서 찾은 벤처 확인 유형과 유효 기간. 명단에는 사업자번호가 없음

import re
from datetime import date
from typing import Any, Dict, FrozenSet, List, Tuple

from crawl.company_repository import SOURCE_WANTED
from crawl.gov_client import Row
from crawl.gov_repository import (
    SOURCE_FSC,
    SOURCE_NPS,
    SOURCE_VENTURE,
    GovTarget,
    Lookup,
)
from crawl.nps_match import clues_of, is_same_district, search_names
from crawl.venture_client import VentureClient

NOT_LISTED = "NOT_LISTED"

_NAME_SEPARATOR = re.compile(r"[\s,/·]+")
_HANGUL = re.compile(r"[가-힣]")


def lookup_certificate(
    client: VentureClient, target: GovTarget, _today: date
) -> Lookup:
    """이름이 정확히 같고 시군구가 같은 줄이 하나일 때만 저장. 대표자의 성이 다르면 다른 회사"""
    found = _match(client, target)
    stored = target.payloads.get(SOURCE_VENTURE)
    if stored is None:
        return found
    if found.payload is None:
        # 이사했거나 새 명단에서 빠짐. 앞서 확인한 기록은 남김
        return Lookup(stored, unchanged=True)
    return _merge(stored, found.payload)


def _match(client: VentureClient, target: GovTarget) -> Lookup:
    reason = NOT_LISTED
    for name in search_names(target.name):
        rows = client.find_by_name(name)
        if not rows:
            continue
        matched = _same_companies(rows, target.payloads)
        if len(matched) > 1:
            return Lookup(reason="SEVERAL_MATCHED")
        if matched:
            row, evidence = matched[0]
            return Lookup(
                {
                    "listed_on": client.listed_on(),
                    "evidence": evidence,
                    "certificates": [row],
                }
            )
        reason = "NO_EVIDENCE"
    return Lookup(reason=reason)


def _same_companies(
    rows: List[Row], payloads: Dict[str, Dict[str, Any]]
) -> List[Tuple[Row, List[str]]]:
    """같은 회사로 볼 줄과 그 근거. 명단의 주소는 시군구까지만 있어 대표자의 성을 함께 봄"""
    addresses = _addresses_of(payloads)
    owners = _surnames(_representatives_of(payloads))
    matched = []
    for row in rows:
        if not any(is_same_district(row["주소"], own) for own in addresses):
            continue
        listed = _surnames(row["대표자명(익명)"])
        if not listed or not owners:
            matched.append((row, ["DISTRICT"]))
        elif listed & owners:
            matched.append((row, ["DISTRICT", "REPRESENTATIVE"]))
    return matched


def _addresses_of(payloads: Dict[str, Dict[str, Any]]) -> List[str]:
    """이미 같은 회사로 확인한 출처의 주소. 본사와 사무실이 다를 수 있어 모두 봄"""
    workplace = payloads.get(SOURCE_NPS, {}).get("workplace") or {}
    corporation = payloads.get(SOURCE_FSC, {}).get("corporation") or {}
    others = (workplace.get("address"), corporation.get("enpBsadr"))
    return [
        *clues_of(payloads[SOURCE_WANTED]).addresses,
        *(address for address in others if address),
    ]


def _representatives_of(payloads: Dict[str, Dict[str, Any]]) -> str:
    detail = (payloads[SOURCE_WANTED].get("summary") or {}).get("detail") or {}
    corporation = payloads.get(SOURCE_FSC, {}).get("corporation") or {}
    names = (detail.get("ownerName"), corporation.get("enpRprFnm"))
    return ",".join(name for name in names if name)


def _surnames(names: str) -> FrozenSet[str]:
    """예: «최**,홍**» → 최, 홍. 영문 이름은 한글 이름과 견줄 수 없어 뺌"""
    words = _NAME_SEPARATOR.split(names)
    return frozenset(word[0] for word in words if _HANGUL.match(word))


def _merge(stored: Dict[str, Any], found: Dict[str, Any]) -> Lookup:
    """새 확인서는 앞에 더하고 지난 확인서는 그대로 둠"""
    known = {_certificate_key(row) for row in stored["certificates"]}
    new = [row for row in found["certificates"] if _certificate_key(row) not in known]
    if not new:
        return Lookup(stored, unchanged=True)
    return Lookup({**found, "certificates": [*new, *stored["certificates"]]})


def _certificate_key(row: Row) -> Tuple[str, str]:
    return row["벤처확인유형"], row["벤처유효시작일"]
