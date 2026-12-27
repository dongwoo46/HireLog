# src/recommend/profile_file.py
#
# 맥북에서 만들어 프로필 화면에 올리는 파일의 형식
#
# 서버의 CareerProfileParser.kt 와 같은 칸, 같은 검사. 한쪽만 바꾸면 올릴 수 없음
# 회사명, 제목, 문장이 실수로 섞이지 않게 정해 둔 칸과 범위 안의 숫자만 허용

import base64
import binascii
import math
from datetime import date
from typing import Any, Dict, List, NamedTuple, Set

import numpy as np

from crawl.tech_stack import tech_names
from recommend.embedding_model import DIMENSION, MODEL_KEY

KIND = "hirelog-career-profile"
VERSION = 2

# 커리어 기록의 주제 이름과 파일에 적는 값. 서버의 CareerTopic.kt 와 같은 목록
TOPIC_CODES = {
    "오너십·결정": "OWNERSHIP",
    "안정성": "STABILITY",
    "사용자 서비스": "USER_SERVICE",
    "협업": "COLLABORATION",
    "대용량·동시성": "SCALE_CONCURRENCY",
    "운영": "OPERATION",
    "주도·전파": "LEADERSHIP",
    "정합성": "CONSISTENCY",
    "성능": "PERFORMANCE",
    "코드 품질": "CODE_QUALITY",
    "기존 개선": "IMPROVEMENT",
    "트러블슈팅": "TROUBLESHOOTING",
    "배움": "LEARNING",
    "고객지향": "CUSTOMER_FOCUS",
    "배포": "DEPLOYMENT",
    "데이터·ML": "DATA_ML",
    "공통화": "COMMON_PLATFORM",
    "실시간": "REALTIME",
}

# float16 이면 파일이 절반이고 코사인 차이는 0.001 아래
_FLOAT = "<f2"
_NORM_TOLERANCE = 0.01
_ROOT_KEYS = {
    "kind",
    "version",
    "model",
    "createdOn",
    "vectors",
    "topics",
    "classifier",
    "skills",
}
_VECTOR_KEYS = {"interestWork", "interestRequirement", "career"}
_TOPIC_KEYS = {"topic", "demand", "gap"}
_SKILL_KEYS = {"skill", "postings"}


class _Range(NamedTuple):
    count: int
    low: float
    high: float


# 실제 값은 평균 0.1, 폭 0.03, 계수 0.3, 절편 4 안쪽(2026-12-27). 글자를 숫자로 읽으면 수천이라 걸림
_CLASSIFIER_RANGES = {
    "mean": _Range(DIMENSION, -1, 1),
    "scale": _Range(DIMENSION, 1e-6, 1),
    "coefficients": _Range(len(TOPIC_CODES) * DIMENSION, -10, 10),
    "intercepts": _Range(len(TOPIC_CODES), -100, 100),
}


class ProfileFileError(ValueError):
    """정해 둔 형식이 아닌 파일. 메시지에 파일 내용을 싣지 않음"""


class LineVectors(NamedTuple):
    """한 줄이 한 행인 길이 1 벡터"""

    interest_work: np.ndarray
    interest_requirement: np.ndarray
    career: np.ndarray


class TopicNeed(NamedTuple):
    topic: str
    # 관심 공고가 요구하는 정도와 내게 부족한 정도. 가장 큰 주제가 1
    demand: float
    gap: float


class SkillCount(NamedTuple):
    """관심 공고에 나온 기술과 그 기술이 나온 공고 수"""

    # 기술 사전의 대표 표기
    skill: str
    postings: int


class TopicClassifier(NamedTuple):
    """줄 벡터를 (x - mean) / scale 로 바꿔 넣는 주제별 로지스틱 회귀. 순서는 TOPIC_CODES"""

    mean: np.ndarray
    scale: np.ndarray
    coefficients: np.ndarray
    intercepts: np.ndarray


def build_profile(
    created_on: str,
    vectors: LineVectors,
    needs: List[TopicNeed],
    classifier: TopicClassifier,
    skills: List[SkillCount],
) -> Dict[str, Any]:
    profile = {
        "kind": KIND,
        "version": VERSION,
        "model": MODEL_KEY,
        "createdOn": created_on,
        "vectors": {
            "interestWork": _encode(vectors.interest_work),
            "interestRequirement": _encode(vectors.interest_requirement),
            "career": _encode(vectors.career),
        },
        "topics": [need._asdict() for need in needs],
        "classifier": {
            name: _encode(values) for name, values in classifier._asdict().items()
        },
        "skills": [skill._asdict() for skill in skills],
    }
    check_profile(profile)
    return profile


def check_profile(profile: Dict[str, Any]) -> None:
    """정해 둔 칸과 숫자만 있는지 확인. 아니면 ProfileFileError."""
    _check_keys(profile, _ROOT_KEYS, "파일")
    if (profile["kind"], profile["version"]) != (KIND, VERSION):
        raise ProfileFileError("이 도구가 만든 파일이 아님")
    if profile["model"] != MODEL_KEY:
        raise ProfileFileError("다른 모델로 만든 벡터")
    _check_date(profile["createdOn"])

    _check_keys(profile["vectors"], _VECTOR_KEYS, "vectors")
    for name, encoded in profile["vectors"].items():
        _check_unit_rows(name, encoded)
    _check_topics(profile["topics"])
    _check_classifier(profile["classifier"])
    _check_skills(profile["skills"])


def _check_keys(value: Any, expected: Set[str], where: str) -> None:
    if not isinstance(value, dict) or set(value) != expected:
        raise ProfileFileError(f"{where} 에 정해 둔 칸이 아닌 것이 있거나 빠짐")


def _check_date(value: Any) -> None:
    try:
        date.fromisoformat(value)
    except (TypeError, ValueError) as exc:
        raise ProfileFileError("createdOn 이 날짜가 아님") from exc


def _check_unit_rows(name: str, encoded: Any) -> None:
    rows = _decode(name, encoded)
    if rows.size == 0 or rows.size % DIMENSION:
        raise ProfileFileError(f"{name} 의 길이가 맞지 않음")
    norms = np.linalg.norm(rows.reshape(-1, DIMENSION), axis=1)
    if np.abs(norms - 1).max() > _NORM_TOLERANCE:
        raise ProfileFileError(f"{name} 에 벡터가 아닌 값이 있음")


def _check_topics(topics: Any) -> None:
    if not isinstance(topics, list):
        raise ProfileFileError("topics 가 목록이 아님")
    for item in topics:
        _check_keys(item, _TOPIC_KEYS, "topics")
        if not all(_is_ratio(item[key]) for key in ("demand", "gap")):
            raise ProfileFileError("topics 의 점수가 0에서 1 사이가 아님")
    if [item["topic"] for item in topics] != list(TOPIC_CODES.values()):
        raise ProfileFileError("topics 가 정해 둔 주제와 순서가 아님")


def _check_classifier(classifier: Any) -> None:
    _check_keys(classifier, set(_CLASSIFIER_RANGES), "classifier")
    for name, expected in _CLASSIFIER_RANGES.items():
        values = _decode(name, classifier[name])
        if values.size != expected.count:
            raise ProfileFileError(f"{name} 의 길이가 맞지 않음")
        if values.min() < expected.low or values.max() > expected.high:
            raise ProfileFileError(f"{name} 에 범위를 벗어난 값이 있음")


def _check_skills(skills: Any) -> None:
    """사전에 있는 이름과 횟수만. 회사명이나 문장이 기술 이름 자리에 들어가지 않게 막음."""
    if not isinstance(skills, list):
        raise ProfileFileError("skills 가 목록이 아님")
    known = tech_names()
    for item in skills:
        _check_keys(item, _SKILL_KEYS, "skills")
        if not isinstance(item["skill"], str) or item["skill"] not in known:
            raise ProfileFileError("skills 에 기술 사전에 없는 이름이 있음")
        if type(item["postings"]) is not int or item["postings"] < 1:
            raise ProfileFileError("skills 의 공고 수가 1 이상이 아님")
    if len({item["skill"] for item in skills}) != len(skills):
        raise ProfileFileError("skills 에 같은 이름이 두 번 있음")


def _is_ratio(value: Any) -> bool:
    return type(value) in (int, float) and math.isfinite(value) and 0 <= value <= 1


def _encode(values: np.ndarray) -> str:
    return base64.b64encode(np.asarray(values).astype(_FLOAT).tobytes()).decode("ascii")


def _decode(name: str, encoded: Any) -> np.ndarray:
    try:
        raw = base64.b64decode(encoded, validate=True)
    except (TypeError, ValueError, binascii.Error) as exc:
        raise ProfileFileError(f"{name} 을 읽을 수 없음") from exc
    if len(raw) % np.dtype(_FLOAT).itemsize:
        raise ProfileFileError(f"{name} 의 길이가 맞지 않음")
    values = np.frombuffer(raw, dtype=_FLOAT).astype(np.float64)
    if not np.isfinite(values).all():
        raise ProfileFileError(f"{name} 에 숫자가 아닌 값이 있음")
    return values
