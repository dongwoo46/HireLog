# src/recommend/taste_model.py
#
# 별점에서 취향을 배우는 가우시안 프로세스(ml-recommendation.md 4절)
#
# 카테고리 점수 = 시작 점수 + 배운 차이, 종합 = 점수 × (정한 비중 + 배운 비중)
# 총점과 항목별 별점이 모두 이 값들의 합이라 한 번에 풂. 배운 차이는 비슷한 공고끼리 비슷함

from datetime import datetime
from itertools import product
from typing import Dict, List, Mapping, NamedTuple, Optional, Sequence, Tuple

import numpy as np

from recommend.categories import CATEGORIES, COMPANY_CATEGORIES, WORK_CATEGORIES
from recommend.taste_signal import Observation

# 비중은 이만큼 총점이 모인 뒤부터 배움
MIN_WEIGHT_RATINGS = 20

_MIDDLE_STARS = 3.0
_MIDDLE = 0.5
# 카테고리 점수 0~1 이 별 1~5개
_STARS_PER_SCORE = 4.0
# 시작 점수의 종합이 별점에서 차지하는 폭(표준편차). 실험에서 쓴 값
_TOTAL_SPREAD = 0.8
_MIN_SPREAD = 0.02
# 사람마다 별점을 후하거나 짜게 주는 정도(분산)
_HABIT = 0.5
# 비중을 100 중 8 만큼은 다르게 볼 수 있다고 둠
_WEIGHT_SPREAD = 0.08
# 배워도 정한 비중의 이만큼은 남김. 모두 0 이 되거나 한 카테고리로 쏠리지 않게 함. LearnedTaste.kt 와 같은 값
_KEPT_SHARE = 0.25
_HALF_LIFE_DAYS = 90
_SECONDS_PER_DAY = 86_400
_SAME_COMPANY = 0.5
# 이보다 많으면 최근 것만. 3,000개로는 931MB 까지 써 서버의 여유 메모리에 가까움(26-12-27)
_MAX_OBSERVATIONS = 2000
# 한 번에 다루는 공고 수. 공고가 늘어도 메모리가 늘지 않게 함
_CHUNK = 1000

_WORK = [CATEGORIES.index(name) for name in WORK_CATEGORIES]
_COMPANY = [CATEGORIES.index(name) for name in COMPANY_CATEGORIES]


class TasteSpace(NamedTuple):
    """공고의 재료. 한 행이 한 공고"""

    job_summary_ids: List[int]
    # 시작 점수. 모르면 NaN
    start: np.ndarray
    # 하는 일을 나타내는 길이 1 벡터
    text: np.ndarray
    # 직군과 연차
    conditions: np.ndarray
    # 회사 번호. 모르면 None
    companies: List[Optional[int]]


class Taste(NamedTuple):
    # 배운 뒤의 카테고리 점수. 모르면 NaN
    scores: np.ndarray
    # 예상 별점 = intercept + slope × (종합 - 0.5)
    expected: np.ndarray
    # 예상 별점을 모르는 정도(표준편차)
    uncertainty: np.ndarray
    # 정한 비중의 몫(합이 1)에 더할 값
    weight_shifts: Dict[str, float]
    intercept: float
    slope: float


class _Setting(NamedTuple):
    # 하는 일이 닮은 정도와 조건이 닮은 정도 가운데 앞의 몫
    text_share: float
    # 배운 차이의 폭(점수의 표준편차)
    spread: float
    noise: float
    # 이유를 고른 별점의 오차에 곱함. 1 이면 이유를 쓰지 않음
    reason: float


_SETTINGS = tuple(
    _Setting(*values)
    for values in product((0.3, 0.7), (0.15, 0.3), (0.7, 1.4), (1.0, 0.5))
)
# 별점이 적으면 어느 설정이 맞는지 알 수 없어 고르지 않음. 40건까지 고른 것과 성적이 같음(26-12-27, 가상 평가자 200명)
_FEW = 20
_FIRST_SETTING = _Setting(text_share=0.7, spread=0.3, noise=0.7, reason=1.0)


class _Parts(NamedTuple):
    """별점이나 예상값이 카테고리 점수의 합에서 어떻게 나오는지. 한 행이 하나"""

    rows: np.ndarray
    # 카테고리마다 곱할 값
    mix: np.ndarray
    # 배울 비중에 곱할 값. 총점에만 있음
    weight_mix: np.ndarray
    is_total: np.ndarray


class _Weighing(NamedTuple):
    """종합을 내는 값. 카테고리 순서"""

    # 정한 비중의 몫. 합이 1
    share: np.ndarray
    # 종합이 1 움직일 때 총점이 움직이는 별 개수
    slope: float
    # 비중을 얼마나 다르게 배울 수 있는지(표준편차). 0 이면 배우지 않음
    freedom: np.ndarray


class _Problem(NamedTuple):
    parts: _Parts
    residual: np.ndarray
    noise: np.ndarray
    has_reason: np.ndarray


def learn_taste(
    space: TasteSpace,
    observations: Sequence[Observation],
    weights: Mapping[str, float],
    now: datetime,
    is_start_only: bool = False,
) -> Taste:
    """is_start_only 는 비교 기준. 취향은 배우지 않고 별점을 후하게 주는 정도만 맞춤."""
    row_of = {number: row for row, number in enumerate(space.job_summary_ids)}
    known = [item for item in observations if item.job_summary_id in row_of]
    known = sorted(known, key=lambda item: item.at)[-_MAX_OBSERVATIONS:]
    weighing = _weigh(space, weights, known)
    if not known:
        return _untouched(space, weighing)

    rows = np.array([row_of[item.job_summary_id] for item in known])
    problem = _problem(space, known, rows, weighing, now)
    solution = _Start(problem) if is_start_only else _best(space, problem)
    return solution.taste(space, weighing, _rated(known, rows))


def _weigh(
    space: TasteSpace, weights: Mapping[str, float], known: Sequence[Observation]
) -> _Weighing:
    share = _shares(weights)
    slope = _TOTAL_SPREAD / max(_spread(_centered(space.start) @ share), _MIN_SPREAD)
    can_weigh = sum(item.is_rating for item in known) >= MIN_WEIGHT_RATINGS
    # 0 으로 둔 것은 보지 않겠다는 뜻이라 배우지 않음
    freedom = np.where(share > 0, _WEIGHT_SPREAD, 0.0) * can_weigh
    return _Weighing(share, slope, freedom)


def _shares(weights: Mapping[str, float]) -> np.ndarray:
    values = np.array([weights[name] for name in CATEGORIES], float)
    return values / values.sum()


def _centered(scores: np.ndarray) -> np.ndarray:
    """가운데에서 벗어난 만큼. 모르면 0."""
    return np.where(np.isfinite(scores), scores - _MIDDLE, 0.0)


def _spread(values: np.ndarray) -> float:
    return float(values.std()) if len(values) else 0.0


def _untouched(space: TasteSpace, weighing: _Weighing) -> Taste:
    middle = _centered(space.start) @ weighing.share
    return Taste(
        scores=space.start,
        expected=_MIDDLE_STARS + weighing.slope * middle,
        uncertainty=np.full(len(space.start), _TOTAL_SPREAD),
        weight_shifts=dict.fromkeys(CATEGORIES, 0.0),
        intercept=_MIDDLE_STARS,
        slope=weighing.slope,
    )


def _rated(known: Sequence[Observation], rows: np.ndarray) -> np.ndarray:
    """직접 별점을 매긴 (공고, 카테고리)."""
    pairs = [
        (row, CATEGORIES.index(name))
        for item, row in zip(known, rows, strict=True)
        # 회사 단계는 어느 카테고리가 좋은지 말해 주지 않음
        if item.categories != COMPANY_CATEGORIES
        for name in item.categories
    ]
    return np.array(pairs, dtype=int).reshape(-1, 2)


def _problem(
    space: TasteSpace,
    known: Sequence[Observation],
    rows: np.ndarray,
    weighing: _Weighing,
    now: datetime,
) -> _Problem:
    is_total = np.array([not item.categories for item in known])
    mix = np.array([_mix_of(item, weighing) for item in known])
    centered = _centered(space.start[rows])
    ages = np.array([(now - item.at).total_seconds() for item in known]).clip(0)
    fading = 0.5 ** (ages / _SECONDS_PER_DAY / _HALF_LIFE_DAYS)
    return _Problem(
        parts=_Parts(
            rows,
            mix,
            centered * weighing.slope * weighing.freedom * is_total[:, None],
            is_total,
        ),
        residual=np.array([item.stars for item in known])
        - _MIDDLE_STARS
        - (mix * centered).sum(1),
        noise=np.array([item.trust.value for item in known]) / fading,
        has_reason=np.array([item.has_reason for item in known]),
    )


def _mix_of(item: Observation, weighing: _Weighing) -> np.ndarray:
    if not item.categories:
        return weighing.share * weighing.slope
    mix = np.zeros(len(CATEGORIES))
    for name in item.categories:
        mix[CATEGORIES.index(name)] = _STARS_PER_SCORE / len(item.categories)
    return mix


# --- 공고끼리 닮은 정도


class _Near:
    """조건이 가까운 정도. 모든 공고와 비슷한 몫은 빼서 별점 하나가 모두를 함께 올리지 않게 함"""

    def __init__(self, values: np.ndarray):
        self._values = values
        # 고르게 고른 공고로 공통인 몫을 잼
        step = -(-len(values) // _CHUNK)
        self._marks = values[::step]
        common = _bell(self._marks, self._marks)
        self._whole = float(common.mean())
        self._scale = 1 / max(1 - self._whole, _MIN_SPREAD)
        self._shared = np.concatenate(
            [
                _bell(values[begin : begin + _CHUNK], self._marks).mean(1)
                for begin in range(0, len(values), _CHUNK)
            ]
        )

    def between(self, left: np.ndarray, right: np.ndarray) -> np.ndarray:
        raw = _bell(self._values[left], self._values[right])
        shared = self._shared[left][:, None] + self._shared[right][None]
        return self._scale * (raw - shared + self._whole)

    def itself(self, rows: np.ndarray) -> np.ndarray:
        return self._scale * (1 - 2 * self._shared[rows] + self._whole)


def _bell(left: np.ndarray, right: np.ndarray) -> np.ndarray:
    squares = (left**2).sum(1)[:, None] + (right**2).sum(1)[None] - 2 * left @ right.T
    return np.exp(-0.5 * squares.clip(0) / left.shape[1])


class _Likeness:
    """공고끼리 닮은 정도 두 벌. 하는 일 쪽과 회사 쪽"""

    def __init__(self, space: TasteSpace):
        self._text = space.text
        filled = np.where(np.isfinite(space.start), space.start, _MIDDLE)
        # 점수가 고르게 퍼졌을 때의 표준편차로 나눔
        scaled = (filled - _MIDDLE) * 12**0.5
        self._near_work = _Near(np.hstack([scaled[:, _WORK], space.conditions]))
        self._near_firm = _Near(scaled[:, _COMPANY])
        # 모르는 회사끼리는 같은 회사가 아님
        self._companies = np.array(
            [
                -row - 1 if company is None else company
                for row, company in enumerate(space.companies)
            ]
        )

    def work(self, left: np.ndarray, right: np.ndarray, share: float) -> np.ndarray:
        text = self._text[left] @ self._text[right].T
        return share * text + (1 - share) * self._near_work.between(left, right)

    def firm(self, left: np.ndarray, right: np.ndarray) -> np.ndarray:
        same = self._companies[left][:, None] == self._companies[right][None]
        near = self._near_firm.between(left, right)
        return _SAME_COMPANY * same + (1 - _SAME_COMPANY) * near

    def itself(self, rows: np.ndarray, share: float) -> Tuple[np.ndarray, np.ndarray]:
        """자기 자신과 닮은 정도. 하는 일 쪽과 회사 쪽"""
        work = share + (1 - share) * self._near_work.itself(rows)
        firm = _SAME_COMPANY + (1 - _SAME_COMPANY) * self._near_firm.itself(rows)
        return work, firm


def _covariance(
    left: _Parts, right: _Parts, work: np.ndarray, firm: np.ndarray, spread: float
) -> np.ndarray:
    """두 값이 함께 움직이는 정도"""
    both_total = np.outer(left.is_total, right.is_total)
    both_aspect = np.outer(~left.is_total, ~right.is_total)
    return (
        spread**2
        * (
            left.mix[:, _WORK] @ right.mix[:, _WORK].T * work
            + left.mix[:, _COMPANY] @ right.mix[:, _COMPANY].T * firm
        )
        + left.weight_mix @ right.weight_mix.T
        + _HABIT * (both_total | both_aspect)
    )


# --- 풀기


class _Start:
    """취향 없이 별점을 후하게 주는 정도만 맞춘 비교 기준"""

    def __init__(self, problem: _Problem):
        totals = problem.parts.is_total
        precision = 1 / problem.noise[totals]
        self._habit = float(
            (problem.residual[totals] * precision).sum()
            / (precision.sum() + 1 / _HABIT)
        )

    def taste(
        self, space: TasteSpace, weighing: _Weighing, _rated_pairs: np.ndarray
    ) -> Taste:
        start = _untouched(space, weighing)
        return start._replace(
            expected=start.expected + self._habit,
            intercept=start.intercept + self._habit,
        )


def _best(space: TasteSpace, problem: _Problem) -> "_Solution":
    """별점을 가장 그럴듯하게 설명하는 설정(주변 가능도)을 고름."""
    likeness = _Likeness(space)
    rows = problem.parts.rows
    settings = _SETTINGS if len(rows) >= _FEW else (_FIRST_SETTING,)
    firm = likeness.firm(rows, rows)
    works = {
        share: likeness.work(rows, rows, share)
        for share in {setting.text_share for setting in settings}
    }
    solutions = (
        _Solution(problem, setting, likeness, works[setting.text_share], firm)
        for setting in settings
    )
    return max(solutions, key=lambda solution: solution.evidence)


class _Solution:
    def __init__(
        self,
        problem: _Problem,
        setting: _Setting,
        likeness: _Likeness,
        work: np.ndarray,
        firm: np.ndarray,
    ):
        self._parts, self._setting, self._likeness = problem.parts, setting, likeness
        reason = np.where(problem.has_reason, setting.reason, 1.0)
        covariance = _covariance(
            self._parts, self._parts, work, firm, setting.spread
        ) + np.diag(problem.noise * setting.noise * reason)
        lower = np.linalg.cholesky(covariance)
        self._covariance = covariance
        self._alpha = np.linalg.solve(covariance, problem.residual)
        self.evidence = float(
            -0.5 * problem.residual @ self._alpha - np.log(np.diag(lower)).sum()
        )

    def taste(self, space: TasteSpace, weighing: _Weighing, rated: np.ndarray) -> Taste:
        shifts = weighing.freedom * (self._parts.weight_mix.T @ self._alpha)
        shifts = np.maximum(shifts, (_KEPT_SHARE - 1) * weighing.share)
        weighed = weighing.share + shifts
        whole = float(weighed.sum())
        difference, uncertainty = self._read(space, weighing)
        scores = self._add(space.start, difference, rated)
        intercept = _MIDDLE_STARS + _HABIT * float(
            self._alpha[self._parts.is_total].sum()
        )
        return Taste(
            scores=scores,
            expected=intercept + weighing.slope * (_centered(scores) @ weighed),
            uncertainty=uncertainty,
            weight_shifts=dict(zip(CATEGORIES, shifts.tolist(), strict=True)),
            intercept=intercept,
            slope=weighing.slope * whole,
        )

    def _add(
        self, start: np.ndarray, difference: np.ndarray, rated: np.ndarray
    ) -> np.ndarray:
        base = start.copy()
        # 모르는 카테고리는 직접 매긴 공고만 앎. 나머지는 «모름» 으로 둠
        for row, column in rated:
            if not np.isfinite(base[row, column]):
                base[row, column] = _MIDDLE
        return (base + difference).clip(0, 1)

    def _read(
        self, space: TasteSpace, weighing: _Weighing
    ) -> Tuple[np.ndarray, np.ndarray]:
        """모든 공고의 배운 차이와 모르는 정도."""
        count = len(space.start)
        difference = np.zeros((count, len(CATEGORIES)))
        uncertainty = np.zeros(count)
        inverse = np.linalg.inv(self._covariance)
        pull = self._parts.mix * self._alpha[:, None]
        centered = _centered(space.start)
        variance = self._setting.spread**2
        for begin in range(0, count, _CHUNK):
            rows = np.arange(begin, min(begin + _CHUNK, count))
            work = self._likeness.work(rows, self._parts.rows, self._setting.text_share)
            firm = self._likeness.firm(rows, self._parts.rows)
            difference[np.ix_(rows, _WORK)] = variance * work @ pull[:, _WORK]
            difference[np.ix_(rows, _COMPANY)] = variance * firm @ pull[:, _COMPANY]
            totals = _Parts(
                rows,
                np.tile(weighing.share * weighing.slope, (len(rows), 1)),
                centered[rows] * weighing.slope * weighing.freedom,
                np.ones(len(rows), dtype=bool),
            )
            uncertainty[rows] = self._deviation(totals, work, firm, inverse)
        return difference, uncertainty

    def _deviation(
        self, totals: _Parts, work: np.ndarray, firm: np.ndarray, inverse: np.ndarray
    ) -> np.ndarray:
        spread = self._setting.spread
        shared = _covariance(totals, self._parts, work, firm, spread)
        like_work, like_firm = self._likeness.itself(
            totals.rows, self._setting.text_share
        )
        before = (
            spread**2
            * (
                (totals.mix[:, _WORK] ** 2).sum(1) * like_work
                + (totals.mix[:, _COMPANY] ** 2).sum(1) * like_firm
            )
            + (totals.weight_mix**2).sum(1)
            + _HABIT
        )
        explained = (shared @ inverse * shared).sum(1)
        return np.sqrt((before - explained).clip(0))
