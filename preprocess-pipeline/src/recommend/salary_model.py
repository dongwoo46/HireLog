# src/recommend/salary_model.py
#
# 회사의 규모와 실적으로 평균 연봉을 예상하는 릿지 회귀. 내가 받을 연봉이 아니라 회사 평균
#
# 정답은 전자공시와 원티드의 실제 평균 연봉. 국민연금 추정값은 월 소득 상한 때문에 높은 연봉을 못 가려 재료로만 씀

import math
from typing import Any, List, Mapping, NamedTuple, Optional, Sequence

import numpy as np

# 이보다 적으면 배우지 않고 실제 값이 있는 회사끼리만 비교(ml-recommendation.md 12절)
MIN_COMPANIES = 50
# 월 소득 상한 659만 원 × 12. 이 근처의 추정값은 실제보다 낮음
_CAPPED_SALARY = 78_000_000
_FOLDS = 5
_STRENGTH = 10.0
# 학습한 회사들의 가운데에서 이만큼(표준편차) 넘게 벗어나면 이만큼으로 봄. 거의 모두 같은 열에서 예상이 터짐
_MAX_DISTANCE = 3.0
_MIN_SCALE = 1e-6
# 예상 범위. 처음 보는 회사 열 곳 중 여덟 곳의 실제 값이 드는 폭
_LOW, _HIGH = 10, 90

Company = Mapping[str, Any]


class SalaryRange(NamedTuple):
    low: int
    expected: int
    high: int


class Validation(NamedTuple):
    """처음 보는 회사로 잰 오차(로그 연봉의 절댓값 평균)"""

    companies: int
    error: float
    # 국민연금 추정값만 쓴 오차. 이보다 나빠지면 모델을 쓰지 않음
    pension_error: float

    @property
    def is_better(self) -> bool:
        return self.error < self.pension_error


class SalaryModel(NamedTuple):
    domains: List[str]
    year: int
    centers: List[float]
    scales: List[float]
    coefficients: List[float]
    intercept: float
    low: float
    high: float

    def predict(self, company: Company) -> SalaryRange:
        row = np.array(_row(company, self.domains, self.year))
        scaled = _scaled(row, np.array(self.centers), np.array(self.scales))
        value = float(scaled @ np.array(self.coefficients) + self.intercept)
        return SalaryRange(
            low=round(math.exp(value + self.low)),
            expected=round(math.exp(value)),
            high=round(math.exp(value + self.high)),
        )


class Trained(NamedTuple):
    model: SalaryModel
    validation: Validation


def train_salary(companies: Sequence[Company], year: int) -> Optional[Trained]:
    """실제 평균 연봉이 있는 회사로 학습. 회사가 모자라면 None."""
    known = [item for item in companies if (item.get("averageSalary") or 0) > 0]
    if len(known) < MIN_COMPANIES:
        return None
    domains = sorted({str(item["domain"]) for item in known if item.get("domain")})
    rows = np.array([_row(company, domains, year) for company in known])
    target = np.log([float(company["averageSalary"]) for company in known])

    # 시험하는 회사가 학습에 들어가지 않게 나눔. 한 줄이 한 회사
    # 번호로 나눔. 회사가 하나 늘 때마다 묶음이 모두 섞이면 예상 범위가 움직임
    folds = np.array([company["companyId"] for company in known]) % _FOLDS
    errors = _held_out_errors(rows, target, folds)
    pension = _held_out_errors(rows[:, :2], target, folds)
    fitted = _fit(rows, target)
    return Trained(
        model=SalaryModel(
            domains=domains,
            year=year,
            centers=fitted.centers.tolist(),
            scales=fitted.scales.tolist(),
            coefficients=fitted.coefficients.tolist(),
            intercept=fitted.intercept,
            low=float(np.percentile(errors, _LOW)),
            high=float(np.percentile(errors, _HIGH)),
        ),
        validation=Validation(
            companies=len(known),
            error=round(float(np.abs(errors).mean()), 4),
            pension_error=round(float(np.abs(pension).mean()), 4),
        ),
    )


class _Fitted(NamedTuple):
    centers: np.ndarray
    scales: np.ndarray
    coefficients: np.ndarray
    intercept: float

    def predict(self, rows: np.ndarray) -> np.ndarray:
        scaled = _scaled(rows, self.centers, self.scales)
        return scaled @ self.coefficients + self.intercept


def _scaled(rows: np.ndarray, centers: np.ndarray, scales: np.ndarray) -> np.ndarray:
    """모르는 칸은 가운데 값으로 봄."""
    filled = np.where(np.isfinite(rows), rows, centers)
    return ((filled - centers) / scales).clip(-_MAX_DISTANCE, _MAX_DISTANCE)


def _held_out_errors(
    rows: np.ndarray, target: np.ndarray, folds: np.ndarray
) -> np.ndarray:
    errors = np.empty(len(target))
    for fold in range(_FOLDS):
        test = folds == fold
        errors[test] = target[test] - _fit(rows[~test], target[~test]).predict(
            rows[test]
        )
    return errors


def _fit(rows: np.ndarray, target: np.ndarray) -> _Fitted:
    known = np.isfinite(rows)
    counts = np.maximum(known.sum(0), 1)
    centers = np.where(known, rows, 0).sum(0) / counts
    scales = np.where(known, rows, centers).std(0)
    scales[scales < _MIN_SCALE] = 1
    scaled = _scaled(rows, centers, scales)
    penalty = _STRENGTH * np.eye(rows.shape[1])
    intercept = float(target.mean())
    coefficients = np.linalg.solve(
        scaled.T @ scaled + penalty, scaled.T @ (target - intercept)
    )
    return _Fitted(centers, scales, coefficients, intercept)


def _row(company: Company, domains: Sequence[str], year: int) -> List[float]:
    """회사 한 곳의 재료. 앞의 두 칸은 국민연금 추정값과 상한에 닿았는지."""
    estimated = company.get("estimatedSalary")
    employees, sales = company.get("employees"), company.get("sales")
    profit, founded = company.get("operatingProfit"), company.get("foundedYear")
    return [
        _log(estimated),
        math.nan if estimated is None else float(estimated >= _CAPPED_SALARY),
        _log(employees),
        _log(sales),
        _log(sales / employees) if sales and employees else math.nan,
        _clip(profit / sales) if profit is not None and sales else math.nan,
        _log(max(year - founded, 1)) if founded else math.nan,
        _percent(company.get("salesGrowthPercent")),
        _percent(company.get("employeeGrowthPercent")),
        _flag(company.get("isVenture")),
        *(float(company.get("domain") == domain) for domain in domains),
    ]


def _log(value: Optional[float]) -> float:
    return math.log(value) if value and value > 0 else math.nan


def _percent(value: Optional[float]) -> float:
    return math.nan if value is None else _clip(value / 100)


def _clip(value: float) -> float:
    # 적자가 매출의 몇 배인 초기 회사 한 곳이 계수를 끌고 가지 않게 함
    return min(max(value, -1.0), 1.0)


def _flag(value: Optional[bool]) -> float:
    return math.nan if value is None else float(value)
