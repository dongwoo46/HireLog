# tests/recommend_tests/taste_samples.py
#
# 취향 학습 시험에 쓰는 공고 자료. 하는 일의 종류(kinds)마다 공고가 이어서 놓임

from datetime import datetime, timedelta
from typing import Any, Dict

import numpy as np

from recommend.categories import CATEGORIES, DEFAULT_WEIGHTS
from recommend.taste_model import TasteSpace
from recommend.taste_signal import Observation, Trust

NOW = datetime(2026, 12, 27, 12, 0)
WEIGHTS = dict(DEFAULT_WEIGHTS)
INDEX = {name: column for column, name in enumerate(CATEGORIES)}


def make_space(count=40, seed=1, companies=None, kinds=2):
    rng = np.random.default_rng(seed)
    start = rng.uniform(0.2, 0.8, (count, len(CATEGORIES)))
    text = rng.normal(0, 0.2, (count, 32))
    text[np.arange(count), np.arange(count) * kinds // max(count, 1)] += 2
    text -= text.mean(0) if count else 0
    return TasteSpace(
        job_summary_ids=list(range(1, count + 1)),
        start=start,
        text=text / np.linalg.norm(text, axis=1, keepdims=True),
        conditions=np.zeros((count, 1)),
        companies=companies or [None] * count,
    )


def total(number, stars, days_ago=0.0, **values):
    return observe(number, (), stars, days_ago, **values)


def observe(number, categories, stars, days_ago=0.0, **values):
    fields: Dict[str, Any] = {
        "job_summary_id": number,
        "categories": categories,
        "stars": stars,
        "trust": Trust.HIGH,
        "at": NOW - timedelta(days=days_ago),
        "has_reason": False,
        "is_rating": not categories,
        "is_even": False,
        **values,
    }
    return Observation(**fields)
