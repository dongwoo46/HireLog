# src/recommend/ranking.py
#
# 값을 직군 안의 순위(0~1)로 바꿈. 모르는 값은 NaN 이고 순위에 끼지 않음

from typing import Sequence

import numpy as np


def group_rank(values: np.ndarray, groups: Sequence[str]) -> np.ndarray:
    """직군마다 가장 낮은 값이 0, 가장 높은 값이 1. 같은 값은 같은 순위."""
    ranks = np.full(len(values), np.nan)
    names = np.asarray(groups)
    for name in set(groups):
        known = (names == name) & np.isfinite(values)
        ranks[known] = _rank(values[known])
    return ranks


def _rank(values: np.ndarray) -> np.ndarray:
    unique, inverse, counts = np.unique(values, return_inverse=True, return_counts=True)
    # 모두 같으면 어느 공고가 나은지 말해 주지 않음
    if len(unique) < 2:
        return np.full(len(values), np.nan)
    below = np.cumsum(counts) - counts
    return (below + (counts - 1) / 2)[inverse] / (len(values) - 1)


def mean_known(parts: Sequence[np.ndarray]) -> np.ndarray:
    """아는 값끼리의 평균. 모두 모르면 NaN."""
    stacked = np.vstack(parts)
    known = np.isfinite(stacked)
    counts = known.sum(0)
    total = np.where(known, stacked, 0).sum(0)
    return np.where(counts > 0, total / np.maximum(counts, 1), np.nan)


def remove_length_effect(
    values: np.ndarray, line_counts: np.ndarray, characters: np.ndarray
) -> np.ndarray:
    """
    글 길이로 설명되는 몫을 뺀 값

    빼지 않으면 성장 점수가 길이와 0.73 으로 함께 움직여 길게 쓴 공고가 위로 옴(26-12-27, 779건)
    """
    logs = np.log(np.column_stack([line_counts, characters]).clip(1))
    design = np.hstack([np.ones((len(logs), 1)), logs, logs**2])
    # 공고가 적으면 길이의 영향과 내용의 차이를 가를 수 없음
    if len(values) <= design.shape[1]:
        return values - values.mean(0)
    return values - design @ np.linalg.lstsq(design, values, rcond=None)[0]
