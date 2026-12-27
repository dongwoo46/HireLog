# src/recommend/taste_check.py
#
# 배운 취향이 시작 점수보다 다음 별점을 잘 맞히는지 확인. 앞의 별점으로 배우고 바로 뒤의 별점을 맞힘

from typing import List, Mapping, NamedTuple, Optional, Sequence

import numpy as np

from recommend.taste_model import TasteSpace, learn_taste
from recommend.taste_signal import Observation

# 이보다 적으면 우연과 가릴 수 없어 비교하지 않음
MIN_RATINGS = 30
# 처음 이만큼은 배우기만 함
_WARM_UP = 10
_BLOCKS = 10
_MAX_TESTED = 200
_TOP = 20
_GOOD_STARS = 4


class Accuracy(NamedTuple):
    # 별점 오차(절댓값 평균)
    error: float
    # 예상 순위와 실제 순위의 상관. 모두 같은 별점이면 0
    rank_correlation: float
    # 가장 높게 예상한 20건 가운데 4점 이상의 비율
    good_share: float


class Comparison(NamedTuple):
    ratings: int
    learned: Accuracy
    start: Accuracy


class TasteCheck(NamedTuple):
    ratings: int
    learned: Accuracy
    start: Accuracy
    is_better: bool
    # 고르게 뽑은 공고의 평점만. 직접 고른 공고는 좋은 쪽으로 치우침
    even: Optional[Comparison]


class _Tested(NamedTuple):
    stars: float
    learned: float
    start: float
    is_even: bool


def check_taste(
    space: TasteSpace,
    observations: Sequence[Observation],
    weights: Mapping[str, float],
) -> Optional[TasteCheck]:
    """평점이 모자라면 None."""
    row_of = {number: row for row, number in enumerate(space.job_summary_ids)}
    ratings = sorted(
        (
            item
            for item in observations
            if item.is_rating and item.job_summary_id in row_of
        ),
        key=lambda item: item.at,
    )
    if len(ratings) < MIN_RATINGS:
        return None
    first = max(_WARM_UP, len(ratings) - _MAX_TESTED)
    tested: List[_Tested] = []
    for block in np.array_split(np.arange(first, len(ratings)), _BLOCKS):
        items = [ratings[index] for index in block]
        tested += _test(space, observations, weights, items, row_of)
    whole = _compare(tested)
    even = [item for item in tested if item.is_even]
    return TasteCheck(
        *whole,
        is_better=whole.learned.error < whole.start.error,
        even=_compare(even) if even else None,
    )


def _test(
    space: TasteSpace,
    observations: Sequence[Observation],
    weights: Mapping[str, float],
    items: Sequence[Observation],
    row_of: Mapping[int, int],
) -> List[_Tested]:
    now = items[0].at
    known = [item for item in observations if item.at < now]
    learned = learn_taste(space, known, weights, now).expected
    start = learn_taste(space, known, weights, now, is_start_only=True).expected
    rows = [row_of[item.job_summary_id] for item in items]
    return [
        _Tested(item.stars, learned[row], start[row], item.is_even)
        for item, row in zip(items, rows, strict=True)
    ]


def _compare(tested: Sequence[_Tested]) -> Comparison:
    stars = np.array([item.stars for item in tested])
    return Comparison(
        ratings=len(tested),
        learned=_accuracy(np.array([item.learned for item in tested]), stars),
        start=_accuracy(np.array([item.start for item in tested]), stars),
    )


def _accuracy(expected: np.ndarray, stars: np.ndarray) -> Accuracy:
    top = np.argsort(-expected, kind="stable")[:_TOP]
    return Accuracy(
        error=round(float(np.abs(expected - stars).mean()), 4),
        rank_correlation=round(_rank_correlation(expected, stars), 4),
        good_share=round(float((stars[top] >= _GOOD_STARS).mean()), 4),
    )


def _rank_correlation(left: np.ndarray, right: np.ndarray) -> float:
    ranks = [_ranks(values) for values in (left, right)]
    if min(rank.std() for rank in ranks) == 0:
        return 0.0
    return float(np.corrcoef(*ranks)[0, 1])


def _ranks(values: np.ndarray) -> np.ndarray:
    """같은 값은 같은 순위."""
    _, inverse, counts = np.unique(values, return_inverse=True, return_counts=True)
    return (np.cumsum(counts) - (counts + 1) / 2)[inverse]
