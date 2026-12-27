# src/recommend/line_match.py
#
# 줄 벡터로 재는 값: 관심 공고와 닮은 정도와 줄의 주제

from typing import Sequence

import numpy as np

from recommend.profile_file import TopicClassifier

# 한 공고의 업무 줄을 가장 닮은 관심 공고 줄 몇 개와 견줄지. 실험에서 쓴 값
_NEAREST = 5
# 공고의 주제는 그 주제가 가장 뚜렷한 두 줄로 봄. 평균은 관계없는 줄이 많을수록 흐려짐
_TOP_LINES = 2


def nearest_interest(lines: Sequence[np.ndarray], interest: np.ndarray) -> np.ndarray:
    """공고마다 관심 공고의 줄과 닮은 정도. 문체처럼 모두에 있는 몫은 평균을 빼서 지움."""
    center = np.vstack(lines).mean(0)
    likes = _unit(interest - interest.mean(0))
    return np.array([_mean_of_top(_unit(rows - center) @ likes.T) for rows in lines])


def topic_logits(rows: np.ndarray, classifier: TopicClassifier) -> np.ndarray:
    """줄마다 주제 18개의 로짓. 0 보다 크면 그 주제."""
    scaled = (rows - classifier.mean) / classifier.scale
    coefficients = classifier.coefficients.reshape(len(classifier.intercepts), -1)
    return scaled @ coefficients.T + classifier.intercepts


def posting_topics(
    lines: Sequence[np.ndarray], classifier: TopicClassifier
) -> np.ndarray:
    """공고마다 주제별로 가장 뚜렷한 줄들의 로짓 평균."""
    return np.array(
        [
            np.sort(topic_logits(rows, classifier), axis=0)[-_TOP_LINES:].mean(0)
            for rows in lines
        ]
    )


def _mean_of_top(similarities: np.ndarray) -> float:
    return float(np.sort(similarities, axis=1)[:, -_NEAREST:].mean())


def _unit(rows: np.ndarray) -> np.ndarray:
    return rows / np.linalg.norm(rows, axis=1, keepdims=True).clip(1e-9)
