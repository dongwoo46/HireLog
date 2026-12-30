# src/crawl/nps_match.py
#
# 원티드 회사와 국민연금 사업장이 같은 회사인지 가리는 근거

import re
import unicodedata
from itertools import takewhile
from typing import (
    Any,
    Dict,
    FrozenSet,
    Iterable,
    List,
    NamedTuple,
    Optional,
    Tuple,
)

_CORPORATE_FORM = re.compile(r"\((?:주|유)\)|주식회사|유한책임회사|유한회사")
_PARENTHESES = re.compile(r"\(([^)]*)\)")
# «테헤란로 98길» 처럼 띄어 쓴 도로명
_SPLIT_ROAD = re.compile(r"(로)\s+(\d+[가-힣]?길)")
_ROAD = re.compile(r".+(?:로|길)")
# 건물 번호가 붙은 도로명까지. «종로구» 와 «구로구» 는 도로명이 아님
_ROAD_WORD = re.compile(r".+(?:로|길)(?:[^가-힣].*)?")
_POSTAL_CODE = re.compile(r"^[(우)\s]*\d{5}\)?\s*")
_CITY = re.compile(r".+[시군]")
_WARD = re.compile(r".+구")
# 여러 시도에 있는 이름. 시도를 모르면 같은 곳이라고 말할 수 없음
_SHARED_DISTRICTS = frozenset(
    {"중구", "동구", "서구", "남구", "북구", "강서구", "고성군"}
)
_REGIONS = {
    "충청북": "충북",
    "충청남": "충남",
    "전라북": "전북",
    "전북": "전북",
    "전라남": "전남",
    "경상북": "경북",
    "경상남": "경남",
}
_REGION_NAMES = frozenset(
    "서울 부산 대구 인천 광주 대전 울산 세종 경기 강원 충북 충남 전북 전남 경북 경남 제주".split()
)
_REGION_SUFFIX = re.compile(r"(?:특별자치|통합특별|광역|특별)?[시도]$")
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
    # 국민연금은 붙여 쓴 이름이 많음
    forms = [form for name in names for form in (name.strip(), re.sub(r"\s", "", name))]
    return list(dict.fromkeys(form for form in forms if form))


def with_workplace_name(name: str, workplace_name: Optional[str]) -> List[str]:
    """찾을 이름 뒤에 국민연금 사업장 이름을 더함. 원티드의 서비스 이름과 법인명이 다른 회사용"""
    # 사업장 이름의 괄호 안은 «일용» 같은 구분이라 회사 이름이 아님
    legal = _PARENTHESES.sub("", _without_form(workplace_name or ""))
    return list(dict.fromkeys([*search_names(name), *search_names(legal)]))


def with_former_name(name: str, former_name: Optional[str]) -> str:
    """search_names 가 지금 이름 다음에 옛 이름으로 찾게 괄호에 붙임. 겹친 괄호는 못 읽어 옛 이름의 것은 뺌"""
    former = _PARENTHESES.sub("", _without_form(former_name or "")).strip(" ()")
    return f"{name} ({former})" if former else name


class _Address(NamedTuple):
    regions: FrozenSet[str]
    cities: FrozenSet[str]
    wards: FrozenSet[str]
    words: Tuple[str, ...]


def is_same_address(workplace: str, company: str) -> bool:
    """시도, 시군구, 도로명이 같은지. 국민연금 주소에는 건물 번호가 없음"""
    ours, theirs = _parse(workplace), _parse(company)
    roads = [word for word in ours.words if _ROAD.fullmatch(word)]
    if not roads or not _is_same_area(ours, theirs):
        return False
    road = re.compile(re.escape(roads[-1]) + r"(?:\d[\d-]*)?")
    return any(road.fullmatch(word) for word in theirs.words)


def is_same_district(ours: str, theirs: str) -> bool:
    """시도와 시군구가 같은지. 시군구가 없는 세종은 시도만 봄"""
    return _is_same_area(_parse(ours), _parse(theirs))


def _is_same_area(ours: _Address, theirs: _Address) -> bool:
    # 어느 한쪽에만 있는 단계는 비교하지 않음. 원티드는 시도나 시를 빼고 적기도 함
    if ours.regions and theirs.regions and not ours.regions & theirs.regions:
        return False
    if ours.cities and theirs.cities and not ours.cities & theirs.cities:
        return False
    if ours.wards and theirs.wards and not ours.wards & theirs.wards:
        return False
    shared = (ours.cities & theirs.cities) | (ours.wards & theirs.wards)
    if ours.regions & theirs.regions:
        return bool(shared) or not (ours.cities or ours.wards)
    return bool(shared - _SHARED_DISTRICTS)


def _parse(address: str) -> _Address:
    text = _SPLIT_ROAD.sub(r"\1\2", unicodedata.normalize("NFKC", address))
    text = _POSTAL_CODE.sub("", text)
    words = tuple(word for word in re.split(r"[\s,]+", text) if word)
    # 도로명 뒤의 건물 이름을 시군구로 읽지 않게 함
    area = list(takewhile(lambda word: not _ROAD_WORD.fullmatch(word), words))
    wards = frozenset(word for word in area if _WARD.fullmatch(word))
    regions = _regions_of(area[0]) if area else frozenset()
    # 시도를 뺀 «제주시» 와 경기도 «광주시». 구가 있는 «광주시» 는 광역시
    if area and (area[0] == "제주시" or area[0] == "광주시" and not wards):
        regions = frozenset()
    cities = area[1:] if regions else area
    return _Address(
        regions,
        frozenset(word for word in cities if _CITY.fullmatch(word)),
        wards,
        words,
    )


def _regions_of(word: str) -> FrozenSet[str]:
    """시도의 짧은 이름. «전남광주통합특별시» 는 둘 다"""
    name = _REGION_SUFFIX.sub("", word)
    parts = {name, name[:2], name[2:]} if len(name) == 4 else {name}
    return frozenset(_REGIONS.get(part, part) for part in parts) & _REGION_NAMES


def _without_form(name: str) -> str:
    return _CORPORATE_FORM.sub("", unicodedata.normalize("NFKC", name))


def _child(node: Any, key: str) -> Dict[str, Any]:
    child = node.get(key) if isinstance(node, dict) else None
    return child if isinstance(child, dict) else {}
