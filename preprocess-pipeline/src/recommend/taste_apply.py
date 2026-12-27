# src/recommend/taste_apply.py
#
# 시작 점수에 회원의 취향을 더함. 시작 점수보다 잘 맞히지 못하면 시작 점수로 되돌림

import math
from datetime import datetime
from typing import Any, Dict, List, NamedTuple, Optional, Sequence, Tuple

import numpy as np

from recommend.categories import CATEGORIES
from recommend.score_input import DEVELOPMENT, OTHER, PLANNING, Posting
from recommend.start_score import PostingScore
from recommend.taste_check import Accuracy, Comparison, TasteCheck, check_taste
from recommend.taste_model import Taste, TasteSpace, learn_taste
from recommend.taste_repository import NewTaste, TasteSource
from recommend.taste_signal import Observation, make_observations

# 근거에 «내 별점» 을 보일 만큼 움직인 점수. 근거가 조금씩 바뀌어 새 행이 쌓이지 않게 이 단위로 적음
_SHOWN_CHANGE = 0.1
_CHECKED_ON = "checkedOn"
_IS_BETTER = "isBetter"


class TasteResult(NamedTuple):
    scores: List[PostingScore]
    # 앞 회차와 같은 자료로 배웠으면 None
    new: Optional[NewTaste]
    # 시작 점수보다 나빠 되돌렸는지
    is_reverted: bool


def apply_taste(
    postings: Sequence[Posting],
    scores: Sequence[PostingScore],
    source: TasteSource,
    now: datetime,
) -> TasteResult:
    signals, saved = source.signals, source.saved
    # 벡터가 아직 없으면 매길 공고가 없음. 다음 회차가 배움
    if not postings or (saved is None and not any(signals)):
        # 판정하지 않았으니 앞 회차의 판정을 그대로 둠
        return TasteResult(list(scores), None, saved is not None and not saved.is_used)

    space = make_space(postings, scores)
    observations = make_observations(signals, _representatives(space))
    validation = _validate(space, observations, source, now)
    is_used = validation.get(_IS_BETTER, True)
    taste = learn_taste(
        space, observations, source.weights, now, is_start_only=not is_used
    )
    known = set(space.job_summary_ids)
    new = NewTaste(
        parameters=_parameters(source, taste),
        validation=validation,
        # 벡터가 있는 활성 공고의 평점만. 학습과 화면이 같은 수를 셈
        ratings=sum(item.job_summary_id in known for item in signals.ratings),
        is_used=is_used,
    )
    return TasteResult(
        scores=[
            _blend(score, taste, row, space.start[row])
            for row, score in enumerate(scores)
        ],
        new=None if _is_same(source, new, now) else new,
        is_reverted=not is_used,
    )


def _parameters(source: TasteSource, taste: Taste) -> Dict[str, Any]:
    return {
        "signals": source.mark,
        "weightShifts": {
            name: round(shift, 4) for name, shift in taste.weight_shifts.items()
        },
        "intercept": round(taste.intercept, 4),
        "slope": round(taste.slope, 4),
    }


def _is_same(source: TasteSource, new: NewTaste, now: datetime) -> bool:
    saved = source.saved
    return (
        saved is not None
        and saved.mark == source.mark
        and saved.validation == new.validation
        # 벡터가 늦게 생긴 공고의 평점이 새로 들어옴
        and saved.ratings == new.ratings
        and saved.created_at.date() == now.date()
    )


def _validate(
    space: TasteSpace,
    observations: Sequence[Observation],
    source: TasteSource,
    now: datetime,
) -> Dict[str, Any]:
    """하루에 한 번만 비교. 그날은 같은 판정을 이어 씀."""
    today = now.date().isoformat()
    before = source.saved.validation if source.saved else {}
    if before.get(_CHECKED_ON) == today:
        return before
    check = check_taste(space, observations, source.weights)
    return {} if check is None else {_CHECKED_ON: today, **_to_json(check)}


def _to_json(check: TasteCheck) -> Dict[str, Any]:
    return {
        _IS_BETTER: check.is_better,
        **_comparison(Comparison(check.ratings, check.learned, check.start)),
        "even": _comparison(check.even) if check.even else None,
    }


def _comparison(item: Comparison) -> Dict[str, Any]:
    return {
        "ratings": item.ratings,
        "learned": _accuracy(item.learned),
        "start": _accuracy(item.start),
    }


def _accuracy(item: Accuracy) -> Dict[str, float]:
    return {
        "error": item.error,
        "rankCorrelation": item.rank_correlation,
        "goodShare": item.good_share,
    }


def _blend(
    score: PostingScore, taste: Taste, row: int, start: np.ndarray
) -> PostingScore:
    scores, evidence = {}, dict(score.evidence)
    for name, value, before in zip(CATEGORIES, taste.scores[row], start, strict=True):
        if not math.isfinite(value):
            continue
        scores[name] = round(float(value), 4)
        if not math.isfinite(before):
            # 공고와 회사에는 근거가 없고 직접 매긴 별점만 있음
            evidence[name] = {"rated": True}
            continue
        steps = round((value - before) / _SHOWN_CHANGE)
        start_high = bool(before >= 0.5)
        if steps == 0 and start_high != bool(value >= 0.5):
            # 조금 움직여 가운데를 넘어도 공고의 사실을 적은 글은 뒤집지 않음
            evidence[name] = {**evidence.get(name, {}), "startHigh": start_high}
        if steps:
            learned = round(steps * _SHOWN_CHANGE, 1)
            evidence[name] = {
                **evidence.get(name, {}),
                "learned": learned,
                "startHigh": start_high,
            }
    return PostingScore(
        score.job_summary_id, scores, evidence, round(float(taste.uncertainty[row]), 2)
    )


def make_space(
    postings: Sequence[Posting], scores: Sequence[PostingScore]
) -> TasteSpace:
    work = _standard([posting.work.mean(0) for posting in postings])
    requirement = _standard([posting.requirement.mean(0) for posting in postings])
    text = work + requirement
    return TasteSpace(
        job_summary_ids=[posting.job_summary_id for posting in postings],
        start=np.array(
            [
                [item.scores.get(name, math.nan) for name in CATEGORIES]
                for item in scores
            ]
        ).reshape(-1, len(CATEGORIES)),
        text=text / np.linalg.norm(text, axis=1, keepdims=True).clip(1e-9),
        conditions=_conditions(postings),
        companies=[posting.company.get("companyId") for posting in postings],
    )


def _standard(rows: Sequence[np.ndarray]) -> np.ndarray:
    """모든 공고에 공통인 몫을 뺌. 빼지 않으면 어느 공고나 서로 닮아 보임."""
    values = np.array(rows)
    return (values - values.mean(0)) / (values.std(0) + 1e-9)


def _conditions(postings: Sequence[Posting]) -> np.ndarray:
    groups = [
        [float(posting.group == name) for name in (DEVELOPMENT, PLANNING, OTHER)]
        for posting in postings
    ]
    known = [item.min_years for item in postings if item.min_years is not None]
    middle = float(np.median(known)) if known else 0.0
    years = np.array(
        [middle if item.min_years is None else item.min_years for item in postings],
        dtype=float,
    )
    scaled = (years - years.mean()) / (years.std() + 1e-9)
    return np.hstack([np.array(groups), scaled[:, None]])


def _representatives(space: TasteSpace) -> Dict[int, int]:
    """회사마다 공고 하나. 회사 쪽 점수는 같은 회사의 공고에 함께 퍼짐."""
    pairs: List[Tuple[Optional[int], int]] = list(
        zip(space.companies, space.job_summary_ids, strict=True)
    )
    return {company: posting for company, posting in pairs if company is not None}
