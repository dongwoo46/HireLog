# src/recommend/score_input.py
#
# 점수 계산에 넣는 공고와 회원의 값

from typing import Any, Dict, List, Mapping, NamedTuple, Optional, Set

import numpy as np

from recommend.posting_text import TextFacts, read_facts
from recommend.profile_file import TopicClassifier

DEVELOPMENT = "DEVELOPMENT"
PLANNING = "PLANNING"
OTHER = "OTHER"
# Spring 의 JobGroup.categoryNames 와 같은 이름
_GROUP_OF_CATEGORY = {
    "IT / Software": DEVELOPMENT,
    "Data / AI": DEVELOPMENT,
    "Infrastructure / Platform": DEVELOPMENT,
    "Security / Quality": DEVELOPMENT,
    "IT Planning / Support": DEVELOPMENT,
    "Product / Planning": PLANNING,
}


# 0 이하면 잘못 읽은 값
_POSITIVE_KEYS = {"employees", "averageSalary", "estimatedSalary", "foundedYear"}


class Posting(NamedTuple):
    job_summary_id: int
    group: str
    facts: TextFacts
    # 업무 글의 글자 수
    work_length: int
    tech_stack: List[str]
    min_years: Optional[int]
    # Spring 이 계산한 회사 값과 비교값(recommend_feature). 아직 없으면 빈 값
    company: Mapping[str, Any]
    judgement: Mapping[str, Any]
    # 비교할 때 쓴 도메인과 내 비교 연봉
    basis: Mapping[str, Any]
    # 한 줄이 한 행인 길이 1 벡터
    work: np.ndarray
    requirement: np.ndarray


class Member(NamedTuple):
    interest_work: np.ndarray
    interest_requirement: np.ndarray
    # 주제마다 관심 공고의 요구 × 내 부족
    growth_need: Dict[str, float]
    # 주제마다 내게 부족한 정도. 가장 부족한 주제가 1
    topic_gap: Dict[str, float]
    classifier: TopicClassifier
    # 관심 공고에 나온 기술(소문자)과 그 기술이 나온 관심 공고의 비율
    interest_skills: Dict[str, float]
    # 최고 관심이나 관심으로 둔 회사의 번호
    interested_companies: Set[int]


def group_of(category_name: str) -> str:
    return _GROUP_OF_CATEGORY.get(category_name, OTHER)


def clean_company(company: Mapping[str, Any]) -> Dict[str, Any]:
    """말이 안 되는 값은 모름으로 바꿈."""
    return {
        key: value
        for key, value in company.items()
        if key not in _POSITIVE_KEYS or (value is not None and value > 0)
    }


def make_posting(
    row: Mapping[str, Any], work: np.ndarray, requirement: np.ndarray
) -> Posting:
    texts = [
        row["responsibilities"],
        row["required_qualifications"],
        row["preferred_qualifications"],
        row["benefits"],
        row["additional_info"],
        row["summary_text"],
    ]
    title = row["brand_position_name"]
    facts = read_facts(title, "\n".join(text for text in texts if text))
    features = row["features"] or {}
    techs = (row["tech_stack"] or "").split(",")
    return Posting(
        job_summary_id=row["id"],
        group=group_of(row["position_category_name"]),
        facts=facts._replace(is_remote=facts.is_remote or bool(row["is_remote"])),
        work_length=len(row["responsibilities"] or title),
        tech_stack=[tech.strip() for tech in techs if tech.strip()],
        min_years=row["min_years"],
        company=clean_company(features.get("company") or {}),
        judgement=features.get("judgement") or {},
        basis=features.get("basis") or {},
        work=np.unique(work, axis=0),
        requirement=requirement,
    )
