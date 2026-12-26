# src/crawl/salary_estimate.py
#
# 국민연금 고지금액으로 추정한 평균 연봉
#
# 월 소득 상한(2026-07 부터 659만 원)까지만 보험료를 매겨 연봉이 높은 회사는 실제보다 낮게 나옴

from typing import Any, Dict, Optional

from crawl.nps_client import NpsMonth

_RATE_BEFORE_2026 = 90
_RATE_2026 = 95
# 2026년부터 2033년까지 해마다 0.5%p 인상(국민연금공단 안내, 2026-12-27 확인)
_YEARLY_INCREASE = 5
_LAST_KNOWN_YEAR = 2033


def estimate_salary(months: Dict[str, NpsMonth]) -> Optional[Dict[str, Any]]:
    """가장 최근 달의 추정 연봉과 계산 근거. 보험료율을 모르거나 값이 없으면 None."""
    if not months:
        return None
    month = max(months)
    latest = months[month]
    rate = _rate_permille(int(month[:4]))
    if rate is None or latest.employees <= 0 or latest.amount <= 0:
        return None
    return {
        "salary": latest.amount * 1000 * 12 // (latest.employees * rate),
        "month": month,
        "employees": latest.employees,
        "amount": latest.amount,
        "rate_permille": rate,
    }


def _rate_permille(year: int) -> Optional[int]:
    if year < 2026:
        return _RATE_BEFORE_2026
    if year > _LAST_KNOWN_YEAR:
        return None
    return _RATE_2026 + _YEARLY_INCREASE * (year - 2026)
