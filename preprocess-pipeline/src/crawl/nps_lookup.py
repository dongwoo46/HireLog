# src/crawl/nps_lookup.py
#
# 원티드 회사와 같은 회사로 확인됐거나 회원이 고른 국민연금 사업장의 달마다 값

from datetime import date
from typing import Any, Dict, List, Optional, Tuple

from crawl.company_repository import SOURCE_WANTED
from crawl.gov_repository import (
    SOURCE_CHOSEN,
    SOURCE_DART,
    SOURCE_ESTIMATE,
    SOURCE_FSC,
    SOURCE_NPS,
    SOURCE_VENTURE,
    GovTarget,
    Lookup,
)
from crawl.nps_client import NpsClient, NpsMonth, Workplace
from crawl.nps_match import clues_of, normalize_name, search_names
from crawl.salary_estimate import estimate_salary

# 자료는 한 달쯤 늦게 나옴. 이보다 오래 안 보이면 없어진 사업장
_MAX_SILENT_MONTHS = 3
_MONTHS_TO_COMPARE = 3
_MAX_SAME_NAMES = 5
# 국민연금의 사업자번호, 사업장 이름, 주소로 계산하거나 대조해 모은 출처
_BUILT_ON_NPS = (SOURCE_ESTIMATE, SOURCE_FSC, SOURCE_DART, SOURCE_VENTURE)
_NO_EVIDENCE = "NO_EVIDENCE"

# 달마다 사업장 목록. 이름과 사업자번호 앞 6자리가 같은 곳이 여럿일 수 있음
_Group = Dict[str, List[Workplace]]


def lookup_company(client: NpsClient, target: GovTarget, today: date) -> Lookup:
    """같은 회사로 확인한 사업장의 달마다 값. 확실하지 않으면 이유만 돌려준다."""
    reader = _MonthReader(client)
    stored = target.payloads.get(SOURCE_NPS)
    if stored is not None:
        if _is_from_chosen(stored, target.payloads):
            return _reread_chosen(client, reader, target, stored)
        return _refresh(client, reader, target)
    if SOURCE_CHOSEN in target.payloads:
        found = _match_chosen(client, reader, target, today)
        # 원티드 값으로 확인 못 한 사업장은 버리고 이름으로 대조 (사용자 결정 2026-12-30)
        if found.payload is not None or SOURCE_WANTED not in target.payloads:
            return found
        if found.reason == _NO_EVIDENCE:
            return _match_names(client, reader, target, today)._replace(
                also_withdrawn=(SOURCE_VENTURE,), rejects_chosen=True
            )
    return _match_names(client, reader, target, today)


def _match_names(
    client: NpsClient, reader: "_MonthReader", target: GovTarget, today: date
) -> Lookup:
    reason = "NAME_NOT_FOUND"
    for name in search_names(target.name):
        found = _match_name(client, reader, target, name, today)
        if found.payload is not None or found.reason == "SEVERAL_MATCHED":
            return found
        if reason == "NAME_NOT_FOUND" and found.reason:
            reason = found.reason
    return _unknown(reason)


def _refresh(client: NpsClient, reader: "_MonthReader", target: GovTarget) -> Lookup:
    """한 번 확인한 회사는 이사하거나 사원 수가 바뀌어도 같은 사업자번호로 이어 간다."""
    stored = target.payloads[SOURCE_NPS]
    for name in search_names(target.name):
        groups = _find_groups(client, name) or {}
        group = groups.get(stored["match"]["business_no"])
        if group:
            return _merge(reader, group, stored)
    return _merge(reader, {}, stored)


def _is_from_chosen(
    stored: Dict[str, Any], payloads: Dict[str, Dict[str, Any]]
) -> bool:
    chosen = payloads.get(SOURCE_CHOSEN)
    return (
        chosen is not None
        and SOURCE_CHOSEN in stored["match"]["evidence"]
        and stored["match"]["business_no"] == chosen["businessNo"]
    )


def _reread_chosen(
    client: NpsClient,
    reader: "_MonthReader",
    target: GovTarget,
    stored: Dict[str, Any],
) -> Lookup:
    group = _chosen_group(client, target.payloads[SOURCE_CHOSEN]) or {}
    match = stored["match"]
    # 원티드를 모으기 전에 저장한 값은 아직 대조 전
    unchecked = match["evidence"] == [SOURCE_CHOSEN]
    if group and unchecked and SOURCE_WANTED in target.payloads:
        evidence = _evidence_of(reader, group, target)
        if not evidence:
            return Lookup(
                reason=_NO_EVIDENCE,
                withdrawn=True,
                also_withdrawn=_BUILT_ON_NPS,
                rejects_chosen=True,
            )
        stored = {**stored, "match": {**match, "evidence": [SOURCE_CHOSEN, *evidence]}}
    return _merge(reader, group, stored)


def _match_chosen(
    client: NpsClient, reader: "_MonthReader", target: GovTarget, today: date
) -> Lookup:
    """회원이 고른 사업장. 다른 지점과 다른 이름은 읽지 않음. 원티드 값이 있으면 근거가 있어야 채택"""
    chosen = target.payloads[SOURCE_CHOSEN]
    group = _chosen_group(client, chosen)
    if group is None:
        return _unknown("TOO_MANY_WORKPLACES")
    if not group or not _is_active(group, today):
        return _unknown("NAME_NOT_FOUND")
    if any(len(places) > 1 for places in group.values()):
        return _unknown("SEVERAL_MATCHED")
    evidence = [SOURCE_CHOSEN]
    if SOURCE_WANTED in target.payloads:
        found = _evidence_of(reader, group, target)
        if not found:
            return _unknown(_NO_EVIDENCE)
        evidence += found
    match = {"business_no": chosen["businessNo"], "evidence": evidence}
    return _merge(reader, group, {"match": match, "months": {}})


def _chosen_group(client: NpsClient, chosen: Dict[str, str]) -> Optional[_Group]:
    """이름, 번호, 주소가 모두 같은 줄. 적힌 이름 그대로 한 번만 찾음. 이름이 흔해 다 읽지 못하면 None"""
    found = client.find_workplaces(chosen["name"])
    if not found.complete:
        return None
    wanted = (chosen["name"], chosen["businessNo"], chosen["address"])
    places = {
        place.seq: place
        for place in found.workplaces
        if (place.name, place.business_no, place.address) == wanted
    }
    return _group_joined(list(places.values())).get(chosen["businessNo"], {})


def _match_name(
    client: NpsClient, reader: "_MonthReader", target: GovTarget, name: str, today: date
) -> Lookup:
    groups = _find_groups(client, name)
    if groups is None:
        return _unknown("TOO_MANY_WORKPLACES")
    active = {no: group for no, group in groups.items() if _is_active(group, today)}
    if not active:
        return _unknown("NAME_NOT_FOUND")
    if len(active) > _MAX_SAME_NAMES:
        return _unknown("TOO_MANY_WORKPLACES")
    evidence = {no: _evidence_of(reader, group, target) for no, group in active.items()}
    matched = [no for no, reasons in evidence.items() if reasons]
    if not matched:
        return _unknown("NO_EVIDENCE")
    number = matched[0]
    if len(matched) > 1 or any(len(places) > 1 for places in active[number].values()):
        return _unknown("SEVERAL_MATCHED")
    match = {"business_no": number, "evidence": evidence[number]}
    return _merge(reader, active[number], {"match": match, "months": {}})


class _MonthReader:
    """같은 달을 두 번 부르지 않게 기억한다."""

    def __init__(self, client: NpsClient):
        self._client = client
        self._read: Dict[int, Tuple[NpsMonth, Dict[str, Any]]] = {}

    def month(self, workplace: Workplace) -> NpsMonth:
        return self._of(workplace)[0]

    def detail(self, workplace: Workplace) -> Dict[str, Any]:
        return self._of(workplace)[1]

    def _of(self, workplace: Workplace) -> Tuple[NpsMonth, Dict[str, Any]]:
        if workplace.seq not in self._read:
            self._read[workplace.seq] = self._client.read_month(workplace)
        return self._read[workplace.seq]


def _unknown(reason: str) -> Lookup:
    return Lookup(reason=reason)


def _find_groups(client: NpsClient, name: str) -> Optional[Dict[str, _Group]]:
    """이름이 정확히 같은 사업장. 이름이 흔해 다 읽지 못하면 None."""
    found = client.find_workplaces(name)
    if not found.complete:
        return None
    # 같은 줄이 두 번 와도 한 번만 셈
    places = {place.seq: place for place in found.workplaces}
    return _group_joined(
        [
            place
            for place in places.values()
            if place.business_no and normalize_name(place.name) == normalize_name(name)
        ]
    )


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


def _evidence_of(reader: _MonthReader, group: _Group, target: GovTarget) -> List[str]:
    clues = clues_of(target.payloads[SOURCE_WANTED])
    places = [place for month in group.values() for place in month]
    recent = sorted(group, reverse=True)[:_MONTHS_TO_COMPARE]
    evidence = []
    if any(clues.has_same_address(place.address) for place in places):
        evidence.append("ADDRESS")
    if clues.has_same_employees(
        [reader.month(place).employees for key in recent for place in group[key]]
    ):
        evidence.append("EMPLOYEES")
    return evidence


def _merge(reader: _MonthReader, group: _Group, stored: Dict[str, Any]) -> Lookup:
    """저장한 달은 다시 부르지 않고 새 달만 더한다."""
    months = dict(stored["months"])
    new_months = {
        month: places[0]
        for month, places in group.items()
        # 어느 곳인지 모르는 달은 비워 둠
        if month not in months and len(places) == 1
    }
    for month, workplace in new_months.items():
        months[month] = reader.month(workplace)._asdict()
    payload = {**stored, "months": months}
    if new_months:
        place = new_months[max(new_months)]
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
    derived = {} if estimate is None else {SOURCE_ESTIMATE: estimate}
    return Lookup(payload, unchanged=not new_months, derived=derived)
