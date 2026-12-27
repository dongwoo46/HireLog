# tests/recommend_tests/score_samples.py
#
# 점수 시험에 쓰는 공고와 회원. 벡터의 앞 18칸이 주제, 그 뒤 두 칸이 관심 공고의 방향이라고 정함

from typing import Any, Dict

import numpy as np

from recommend.posting_text import read_facts
from recommend.profile_file import TOPIC_CODES, TopicClassifier
from recommend.score_input import DEVELOPMENT, Member, Posting

TOPICS = list(TOPIC_CODES.values())
LIKED, OTHER_WORK = len(TOPICS), len(TOPICS) + 1
SIZE = len(TOPICS) + 2


def line(*marks, noise=0.05, seed=0):
    """marks 에 적은 주제나 방향이 뚜렷한 줄 하나"""
    values = np.random.default_rng(seed).normal(0, noise, SIZE)
    for mark in marks:
        values[TOPICS.index(mark) if isinstance(mark, str) else mark] += 1
    return values / np.linalg.norm(values)


def make_posting(number, lines=None, **values):
    rows = lines or [line(OTHER_WORK, seed=number), line(seed=1000 + number)]
    text = values.pop("text", "")
    title = values.pop("title", "백엔드 개발자")
    fields: Dict[str, Any] = {
        "job_summary_id": number,
        "group": DEVELOPMENT,
        "facts": read_facts(title, text),
        "work_length": 40 * len(rows),
        "tech_stack": [],
        "min_years": None,
        "company": {},
        "judgement": {},
        "basis": {},
        "work": np.unique(np.array(rows), axis=0),
        "requirement": np.array(rows),
        **values,
    }
    return Posting(**fields)


def make_member(**values):
    count = len(TOPICS)
    # 한 방향뿐이면 평균을 뺄 때 그 방향이 지워짐
    interests = [LIKED] * 6 + ["LEARNING"] * 3
    fields: Dict[str, Any] = {
        "interest_work": np.array(
            [line(mark, seed=n) for n, mark in enumerate(interests)]
        ),
        "interest_requirement": np.array(
            [line(mark, seed=n + 9) for n, mark in enumerate(interests)]
        ),
        "growth_need": {topic: 0.1 for topic in TOPICS} | {"CONSISTENCY": 1.0},
        "topic_gap": {"CONSISTENCY": 1.0, "OPERATION": 0.7, "LEARNING": 0.3},
        "classifier": TopicClassifier(
            mean=np.zeros(SIZE),
            scale=np.ones(SIZE),
            coefficients=(np.eye(count, SIZE) * 4).ravel(),
            intercepts=np.full(count, -2.0),
        ),
        "interest_skills": {},
        "interested_companies": set(),
        **values,
    }
    return Member(**fields)
