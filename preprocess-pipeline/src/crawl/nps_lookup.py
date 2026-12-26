# src/crawl/nps_lookup.py
#
# 원티드 회사와 같은 회사로 확인된 국민연금 사업장의 달마다 값

from datetime import date
from typing import Any, Dict, List, NamedTuple, Optional, Tuple

from crawl.nps_client import NpsClient, NpsMonth, Workplace
from crawl.nps_match import clues_of, normalize_name, search_names
from crawl.nps_repository import NpsTarget
from crawl.salary_estimate import estimate_salary

# 자료는 한 달쯤 늦게 나옴. 이보다 오래 안 보이면 없어진 사업장
_MAX_SILENT_MONTHS = 3
_MONTHS_TO_COMPARE = 3
_MAX_SAME_NAMES = 5

# 달마다 사업장 목록. 같은 달에 여럿이면 지점
_Group = Dict[str, List[Workplace]]


class Lookup(NamedTuple):
    payload: Optional[Dict[str, Any]]
    estimate: Optional[Dict[str, Any]]
    # 확인하지 못한 이유
    reason: Optional[str]


def lookup_company(client: NpsClient, target: NpsTarget, today: date) -> Lookup:
    """같은 회사로 확인한 사업장의 달마다 값. 확실하지 않으면 이유만 돌려준다."""
    groups = _find_groups(client, target.name)
    reader = _MonthReader(client)
    if target.stored is not None:
        # 한 번 확인한 회사는 이사하거나 사원 수가 바뀌어도 같은 사업자번호로 이어 감
        group = (groups or {}).get(target.stored["match"]["business_no"], {})
        return _merge(reader, group, target.stored)
    if groups is None:
        return _unknown("TOO_MANY_WORKPLACES")

    active = {no: group for no, group in groups.items() if _is_active(group, today)}
    if not active:
        return _unknown("NAME_NOT_FOUND")
    if len(active) > _MAX_SAME_NAMES:
        return _unknown("TOO_MANY_WORKPLACES")
    evidence = {no: _evidence_of(reader, group, target) for no, group in active.items()}
    matched = [no for no, reasons in evidence.items() if reasons]
    if len(matched) != 1:
        return _unknown("SEVERAL_MATCHED" if matched else "NO_EVIDENCE")
    number = matched[0]
    match = {"business_no": number, "evidence": evidence[number]}
    return _merge(reader, active[number], {"match": match, "months": {}})


class _MonthReader:
    """같은 달을 두 번 부르지 않게 기억한다."""

    def __init__(self, client: NpsClient):
        self._client = client
        self._read: Dict[int, Tuple[NpsMonth, Dict[str, Any]]] = {}

    def month(self, workplaces: List[Workplace]) -> NpsMonth:
        months = [self._of(workplace)[0] for workplace in workplaces]
        return NpsMonth(*(sum(values) for values in zip(*months)))

    def detail(self, workplace: Workplace) -> Dict[str, Any]:
        return self._of(workplace)[1]

    def _of(self, workplace: Workplace) -> Tuple[NpsMonth, Dict[str, Any]]:
        if workplace.seq not in self._read:
            self._read[workplace.seq] = self._client.read_month(workplace)
        return self._read[workplace.seq]


def _unknown(reason: str) -> Lookup:
    return Lookup(None, None, reason)


def _find_groups(client: NpsClient, name: str) -> Optional[Dict[str, _Group]]:
    """이름이 정확히 같은 사업장. 이름이 흔해 다 읽지 못하면 None."""
    names = search_names(name)
    accepted = {normalize_name(found) for found in names}
    for searched in names:
        found = client.find_workplaces(searched)
        if not found.complete:
            return None
        same = [
            place
            for place in found.workplaces
            if place.business_no and normalize_name(place.name) in accepted
        ]
        groups = _group_joined(same)
        if groups:
            return groups
    return {}


def _group_joined(places: List[Workplace]) -> Dict[str, _Group]:
    """가입 중인 사업장을 사업자번호, 달로 묶는다. 나중 달에 탈퇴했으면 뺀다."""
    groups: Dict[str, _Group] = {}
    withdrawn: Dict[str, str] = {}
    for place in places:
        if place.joined:
            months = groups.setdefault(place.business_no, {})
            months.setdefault(place.month, []).append(place)
        else:
            last = withdrawn.get(place.business_no, "")
            withdrawn[place.business_no] = max(last, place.month)
    return {
        no: group for no, group in groups.items() if max(group) >= withdrawn.get(no, "")
    }


def _is_active(group: _Group, today: date) -> bool:
    latest = max(group)
    silent = (today.year - int(latest[:4])) * 12 + today.month - int(latest[4:])
    return silent <= _MAX_SILENT_MONTHS


def _evidence_of(reader: _MonthReader, group: _Group, target: NpsTarget) -> List[str]:
    clues = clues_of(target.wanted)
    places = [place for month in group.values() for place in month]
    recent = sorted(group, reverse=True)[:_MONTHS_TO_COMPARE]
    evidence = []
    if any(clues.has_same_address(place.address) for place in places):
        evidence.append("ADDRESS")
    if clues.has_same_employees([reader.month(group[key]).employees for key in recent]):
        evidence.append("EMPLOYEES")
    return evidence


def _merge(reader: _MonthReader, group: _Group, stored: Dict[str, Any]) -> Lookup:
    """저장한 달은 다시 부르지 않고 새 달만 더한다."""
    months = dict(stored["months"])
    new_months = [month for month in group if month not in months]
    for month in new_months:
        months[month] = reader.month(group[month])._asdict()
    payload = {**stored, "months": months}
    if new_months:
        place = group[max(group)][0]
        detail = reader.detail(place)
        payload["workplace"] = {
            "name": place.name,
            "address": place.address,
            "industry": detail["vldtVlKrnNm"],
            "joined_on": detail["adptDt"],
        }
    estimate = estimate_salary(
        {key: NpsMonth(**value) for key, value in months.items()}
    )
    return Lookup(payload, estimate, None)
