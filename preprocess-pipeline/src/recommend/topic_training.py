# src/recommend/topic_training.py
#
# 관심 공고의 줄과 주제로 주제 분류기를 학습. 맥북 도구에서만 씀

from typing import Dict, List, NamedTuple

import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import average_precision_score
from sklearn.model_selection import GroupKFold

from recommend.career_source import InterestLine
from recommend.profile_file import TOPIC_CODES, TopicClassifier

# 주제마다 수십 줄뿐이라 강하게 줄임. 회사를 나눈 검증으로 고른 값
_STRENGTH = 0.01
_MAX_ITERATIONS = 500
_FOLDS = 5


class TopicScore(NamedTuple):
    # 정밀도 평균(AP)과 아무렇게나 찍었을 때의 값
    precision: float
    base_rate: float


def train_topics(vectors: np.ndarray, lines: List[InterestLine]) -> TopicClassifier:
    labels = _labels(lines)
    mean, scale = vectors.mean(0), vectors.std(0)
    scaled = (vectors - mean) / scale
    models = [_fit(scaled, labels[:, topic]) for topic in range(labels.shape[1])]
    return TopicClassifier(
        mean=mean,
        scale=scale,
        coefficients=np.vstack([model.coef_[0] for model in models]),
        intercepts=np.array([model.intercept_[0] for model in models]),
    )


def score_topics(
    vectors: np.ndarray, lines: List[InterestLine]
) -> Dict[str, TopicScore]:
    """처음 보는 회사의 줄로 잰 주제별 정확도."""
    labels = _labels(lines)
    groups = [line.company for line in lines]
    predicted = np.zeros(labels.shape)
    for train, test in GroupKFold(_FOLDS).split(vectors, groups=groups):
        mean, scale = vectors[train].mean(0), vectors[train].std(0)
        for topic in range(labels.shape[1]):
            model = _fit((vectors[train] - mean) / scale, labels[train, topic])
            predicted[test, topic] = model.predict_proba(
                (vectors[test] - mean) / scale
            )[:, 1]
    return {
        code: TopicScore(
            precision=average_precision_score(labels[:, topic], predicted[:, topic]),
            base_rate=labels[:, topic].mean(),
        )
        for topic, code in enumerate(TOPIC_CODES.values())
    }


def _labels(lines: List[InterestLine]) -> np.ndarray:
    return np.array(
        [[code in line.topics for code in TOPIC_CODES.values()] for line in lines]
    )


def _fit(vectors: np.ndarray, labels: np.ndarray) -> LogisticRegression:
    model = LogisticRegression(
        C=_STRENGTH, class_weight="balanced", max_iter=_MAX_ITERATIONS
    )
    return model.fit(vectors, labels)
