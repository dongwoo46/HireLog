# src/crawl/dart_lookup.py
#
# 금융위에서 확인한 법인의 사업보고서. 상장사처럼 공시 의무가 있는 회사만 나옴

from datetime import date
from typing import Any, Dict

from crawl.dart_client import DartClient
from crawl.gov_client import GovApiError, Row
from crawl.gov_repository import SOURCE_DART, SOURCE_FSC, GovTarget, Lookup

NO_REPORT = "NO_REPORT"
NO_DART_NUMBER = "NO_DART_NUMBER"

# 올해와 앞선 3년. 결산월에 따라 올해 이름의 보고서가 이미 나왔을 수 있음
_YEARS = 4


def lookup_disclosure(client: DartClient, target: GovTarget, today: date) -> Lookup:
    """금융위가 준 DART 번호의 회사가 같은 법인일 때만 저장"""
    corporation = target.payloads[SOURCE_FSC]["corporation"]
    stored = target.payloads.get(SOURCE_DART)
    corp_code = (
        stored["company"]["corp_code"] if stored else corporation["fssCorpUnqNo"]
    )
    if not corp_code:
        return Lookup(reason=NO_DART_NUMBER)
    company = client.read_company(corp_code)
    if not _is_same(company, corporation):
        if stored:
            raise GovApiError("stored company has another corporation number")
        return Lookup(reason="NO_EVIDENCE")
    reports = _read_reports(client, corp_code, today.year)
    if stored:
        merged = _merge(stored["reports"], reports)
        return Lookup({"company": company, "reports": merged}, unchanged=True)
    if not reports:
        return Lookup(reason=NO_REPORT)
    return Lookup({"company": company, "reports": reports})


def _is_same(company: Row, corporation: Row) -> bool:
    """법인번호로 확인. DART 에 법인번호가 비어 있을 때만 사업자번호로 확인"""
    for ours, theirs in (("crno", "jurir_no"), ("bzno", "bizr_no")):
        number = company.get(theirs)
        if number:
            return number == corporation[ours]
    return False


def _read_reports(client: DartClient, corp_code: str, this_year: int) -> Dict[str, Any]:
    """해마다 직원과, 가장 최근 재무 하나. 재무는 한 보고서에 3년치가 들어 있음"""
    reports = {}
    has_finances = False
    for year in range(this_year, this_year - _YEARS, -1):
        finances = [] if has_finances else client.read_finances(corp_code, year)
        has_finances = has_finances or bool(finances)
        employees = client.read_employees(corp_code, year)
        if finances or employees:
            reports[str(year)] = {"finances": finances, "employees": employees}
    return reports


def _merge(old: Dict[str, Any], new: Dict[str, Any]) -> Dict[str, Any]:
    """빈 표가 오면 앞서 모은 표를 남김"""
    merged = dict(old)
    for year, report in new.items():
        kept = old.get(year, {})
        merged[year] = {
            name: rows or kept.get(name, []) for name, rows in report.items()
        }
    return merged
