# src/recommend/taste_signal.py
#
# 회원이 남긴 평점, 지원, 회사 단계를 학습할 값(별 1~5개)으로 바꿈(ml-recommendation.md 4절)

from datetime import datetime
from enum import Enum
from typing import Dict, Iterator, List, Mapping, NamedTuple, Optional, Tuple

from recommend.categories import COMPANY_CATEGORIES

# 이름은 Spring 의 RatingAspect. 서류, 과제, 면접은 취향이 아니라 뺌
ASPECT_CATEGORIES: Dict[str, Tuple[str, ...]] = {
    "CAREER_VALUE": ("GROWTH",),
    "GROWTH": ("GROWTH",),
    "DIRECTION": ("DIRECTION",),
    "WORK": ("DIRECTION",),
    "TECH": ("TECH",),
    "DOMAIN": ("DOMAIN",),
    "PAY": ("PAY",),
    "CULTURE": ("CULTURE",),
    "SCALE": ("SCALE",),
    "FAME": ("FAME",),
    "ROLE": ("ROLE",),
    "WORK_STYLE": ("WORK_STYLE",),
    "COMPANY": ("STABILITY", "COMPANY_GROWTH"),
}
# 별점 항목이 없는 두 카테고리는 이유로도 배움
_REASON_STARS = {
    "STABLE": ("STABILITY", 5.0),
    "UNSTABLE": ("STABILITY", 1.0),
    "FAST_GROWING": ("COMPANY_GROWTH", 5.0),
}
_INTENT_STARS = {"APPLY_NOW": 5.0, "CONSIDER": 3.5, "NO": 1.5}
_LEVEL_STARS = {"TOP": 5.0, "INTERESTED": 4.0, "WATCHING": 3.0, "EXCLUDED": 1.0}
_APPLIED_STARS = 5.0
_OPENED_STARS = 3.5
_TOTAL: Tuple[str, ...] = ()


class Trust(Enum):
    """값은 별 개수로 본 오차의 분산"""

    HIGH = 0.36
    MEDIUM = 1.0
    LOW = 2.25


class Rating(NamedTuple):
    job_summary_id: int
    stars: int
    aspects: Mapping[str, int]
    reasons: Mapping[str, List[str]]
    apply_intent: Optional[str]
    source: str
    rated_at: datetime


class PostingAction(NamedTuple):
    job_summary_id: int
    at: datetime


class CompanyLevel(NamedTuple):
    company_id: int
    level: str
    at: datetime


class Signals(NamedTuple):
    ratings: List[Rating]
    applied: List[PostingAction]
    # 원문을 연 공고
    opened: List[PostingAction]
    levels: List[CompanyLevel]


class Observation(NamedTuple):
    job_summary_id: int
    # 별을 매긴 카테고리. 비면 총점, 여럿이면 그 평균
    categories: Tuple[str, ...]
    stars: float
    trust: Trust
    at: datetime
    has_reason: bool = False
    # 회원이 직접 매긴 총점
    is_rating: bool = False
    # 고르게 뽑아 준 공고라 좋은 쪽으로 치우치지 않은 평점
    is_even: bool = False


def make_observations(
    signals: Signals, company_postings: Mapping[int, int]
) -> List[Observation]:
    """company_postings 는 회사마다 대표 공고. 공고가 없는 회사의 단계는 쓸 수 없음."""
    observations = [item for rating in signals.ratings for item in _of_rating(rating)]
    observations += [
        Observation(item.job_summary_id, _TOTAL, _APPLIED_STARS, Trust.HIGH, item.at)
        for item in signals.applied
    ]
    clearer = {item.job_summary_id for item in (*signals.ratings, *signals.applied)}
    observations += [
        Observation(item.job_summary_id, _TOTAL, _OPENED_STARS, Trust.LOW, item.at)
        for item in signals.opened
        if item.job_summary_id not in clearer
    ]
    observations += [
        Observation(
            company_postings[item.company_id],
            COMPANY_CATEGORIES,
            _LEVEL_STARS[item.level],
            Trust.MEDIUM,
            item.at,
        )
        for item in signals.levels
        if item.company_id in company_postings
    ]
    return observations


def _of_rating(rating: Rating) -> Iterator[Observation]:
    posting, at = rating.job_summary_id, rating.rated_at
    yield Observation(
        posting,
        _TOTAL,
        float(rating.stars),
        Trust.HIGH,
        at,
        is_rating=True,
        is_even=rating.source != "DIRECT",
    )
    if rating.apply_intent in _INTENT_STARS:
        stars = _INTENT_STARS[rating.apply_intent]
        yield Observation(posting, _TOTAL, stars, Trust.HIGH, at)
    for aspect, stars in rating.aspects.items():
        if aspect in ASPECT_CATEGORIES:
            yield Observation(
                posting,
                ASPECT_CATEGORIES[aspect],
                float(stars),
                Trust.HIGH,
                at,
                has_reason=bool(rating.reasons.get(aspect)),
            )
    for reason in (name for names in rating.reasons.values() for name in names):
        if reason in _REASON_STARS:
            category, stars = _REASON_STARS[reason]
            yield Observation(posting, (category,), stars, Trust.HIGH, at)
