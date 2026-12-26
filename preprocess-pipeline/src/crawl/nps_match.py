# src/crawl/nps_match.py
#
# 원티드 회사와 국민연금 사업장이 같은 회사인지 가리는 근거

import re
import unicodedata
from typing import Any, Dict, Iterable, List, NamedTuple, Optional, Tuple

_CORPORATE_FORM = re.compile(r"\((?:주|유)\)|주식회사|유한책임회사|유한회사")
_PARENTHESES = re.compile(r"\(([^)]*)\)")
# «테헤란로 98길» 처럼 띄어 쓴 도로명
_SPLIT_ROAD = re.compile(r"(로)\s+(\d+[가-힣]?길)")
_ROAD = re.compile(r".+(?:로|길)")
_DISTRICT = re.compile(r".+[시군구]")
# 이보다 적으면 다른 회사와 우연히 같을 수 있음
MIN_EMPLOYEES_TO_COMPARE = 10


class CompanyClues(NamedTuple):
    """원티드가 알려 준 대조값. 없으면 비어 있음"""

    addresses: Tuple[str, ...]
    employees: Optional[int]

    def has_same_address(self, workplace_address: str) -> bool:
        return any(is_same_address(workplace_address, own) for own in self.addresses)

    def has_same_employees(self, counts: Iterable[int]) -> bool:
        return (
            self.employees is not None
            and self.employees >= MIN_EMPLOYEES_TO_COMPARE
            and self.employees in counts
        )


def clues_of(wanted: Dict[str, Any]) -> CompanyClues:
    address = _child(wanted.get("info"), "address")
    location = _child(_child(address, "geo_location"), "n_location")
    addresses = (address.get("full_location"), location.get("road_address"))
    employee = _child(wanted.get("summary"), "employee")
    total = employee.get("total") if employee.get("source") == "NPS" else None
    return CompanyClues(
        tuple(value for value in addresses if isinstance(value, str) and value),
        total if isinstance(total, int) else None,
    )


def normalize_name(name: str) -> str:
    """법인 표시, 괄호 안 별칭, 띄어쓰기를 뺀 이름."""
    outside = _PARENTHESES.sub("", _without_form(name))
    return re.sub(r"\s", "", outside).lower()


def search_names(name: str) -> List[str]:
    """찾을 이름. 괄호 앞 이름 먼저, 없으면 괄호 안 이름."""
    plain = _without_form(name)
    names = [_PARENTHESES.sub("", plain), *_PARENTHESES.findall(plain)]
    trimmed = [found.strip() for found in names]
    # 국민연금은 붙여 쓴 이름이 많음
    joined = [found.replace(" ", "") for found in trimmed]
    return list(dict.fromkeys(found for found in (*trimmed, *joined) if found))


def is_same_address(workplace: str, company: str) -> bool:
    """시군구와 도로명이 같은지. 국민연금 주소에는 건물 번호가 없음"""
    ours, theirs = _address_words(workplace), _address_words(company)
    roads = [word for word in ours if _ROAD.fullmatch(word)]
    if not roads or not theirs:
        return False
    districts = {word for word in ours[1:] if _DISTRICT.fullmatch(word)}
    # 세종은 시군구가 없어 시도 앞 두 글자로 비교
    same_area = (
        bool(districts & set(theirs)) if districts else ours[0][:2] == theirs[0][:2]
    )
    road = re.compile(re.escape(roads[-1]) + r"(?:\d[\d-]*)?")
    return same_area and any(road.fullmatch(word) for word in theirs)


def _address_words(address: str) -> List[str]:
    text = _SPLIT_ROAD.sub(r"\1\2", unicodedata.normalize("NFKC", address))
    return [word for word in re.split(r"[\s,]+", text) if word]


def _without_form(name: str) -> str:
    return _CORPORATE_FORM.sub("", unicodedata.normalize("NFKC", name))


def _child(node: Any, key: str) -> Dict[str, Any]:
    child = node.get(key) if isinstance(node, dict) else None
    return child if isinstance(child, dict) else {}
