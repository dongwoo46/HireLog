# src/recommend/career_source.py
#
# 맥북의 커리어 기록 폴더 읽기. 서버에서는 쓰지 않음
# 읽은 문장은 벡터로 바꾸는 데만 쓰고 출력하거나 저장하지 않음

import json
import re
from collections import Counter
from pathlib import Path
from typing import Dict, List, NamedTuple, Set

from crawl.tech_stack import find_techs
from recommend.profile_file import TOPIC_CODES, SkillCount, TopicNeed

KIND_WORK = "업무"
KIND_REQUIREMENT = "자격"
_KINDS = (KIND_WORK, KIND_REQUIREMENT, "우대")

# 평가 항목 표: | 번호 | 내용 | 구분 | 점수 | 근거 | 주제 |
_ROW = re.compile(
    r"^\| *[A-Z]+\d+ *\|([^|]+)\|([^|]+)\|[^|]+\|[^|]+\|([^|]+)\|", re.MULTILINE
)
_SUMMARY = re.compile(r"^## 한 줄 요약.*?\n+(.+)", re.MULTILINE)
_TITLE = re.compile(r"^# (.+)", re.MULTILINE)
_ORIGINAL = re.compile(r"^## 공고 원문.*?\n(.*?)(?=^## |\Z)", re.MULTILINE | re.DOTALL)
_MAX_CAREER_LENGTH = 300


class InterestLine(NamedTuple):
    posting: str
    # 시험용 회사가 학습에 섞이지 않게 나누는 기준. 파일 이름의 첫 낱말
    company: str
    text: str
    kind: str
    topics: Set[str]


def read_interest_lines(base: Path) -> List[InterestLine]:
    """관심 공고의 업무, 자격, 우대 항목."""
    lines = []
    for path in sorted((base / "jds").glob("*.md")):
        for text, kind, topics in _ROW.findall(path.read_text(encoding="utf-8")):
            if kind.strip() in _KINDS:
                lines.append(
                    InterestLine(
                        posting=path.stem,
                        company=path.stem.split("-")[0],
                        text=text.strip(),
                        kind=kind.strip(),
                        topics=_topic_codes(topics),
                    )
                )
    return lines


def read_career_lines(base: Path) -> List[str]:
    """커리어 기록의 한 줄 요약. 없으면 제목이고 둘 다 없으면 건너뜀."""
    lines = []
    for path in sorted((base / "entries").glob("*.md")):
        text = path.read_text(encoding="utf-8")
        found = _SUMMARY.search(text) or _TITLE.search(text)
        if found:
            lines.append(found.group(1).strip()[:_MAX_CAREER_LENGTH])
    return lines


def read_interest_skills(base: Path) -> List[SkillCount]:
    """관심 공고 원문에 나온 기술과 공고 수. 많이 나온 것부터."""
    counts: Counter = Counter()
    for path in (base / "jds").glob("*.md"):
        found = _ORIGINAL.search(path.read_text(encoding="utf-8"))
        if found:
            counts.update(find_techs(found.group(1)))
    ordered = sorted(counts.items(), key=lambda item: (-item[1], item[0]))
    return [SkillCount(skill, postings) for skill, postings in ordered]


def read_topic_needs(base: Path) -> List[TopicNeed]:
    """주제마다 관심 공고가 요구하는 정도와 내게 부족한 정도."""
    demand: Counter = Counter()
    for _, topics in _topics_by_posting(base).items():
        demand.update(topics)

    weight: Counter = Counter()
    gap: Counter = Counter()
    rows = json.loads(
        (base / "priorities" / "common-map.json").read_text(encoding="utf-8")
    )
    for row in rows:
        for topic in _topic_codes(row["topic"]):
            weight[topic] += row["weight"]
            gap[topic] += row["gap"]

    shortage = {topic: gap[topic] / weight[topic] for topic in weight if weight[topic]}
    most_demanded = max(demand.values(), default=0) or 1
    most_short = max(shortage.values(), default=0) or 1
    return [
        TopicNeed(
            topic=topic,
            demand=round(demand[topic] / most_demanded, 4),
            gap=round(shortage.get(topic, 0) / most_short, 4),
        )
        for topic in TOPIC_CODES.values()
    ]


def _topics_by_posting(base: Path) -> Dict[str, Set[str]]:
    topics: Dict[str, Set[str]] = {}
    for line in read_interest_lines(base):
        topics.setdefault(line.posting, set()).update(line.topics)
    return topics


def _topic_codes(raw: str) -> Set[str]:
    """쉼표로 나열한 주제. 항목 번호(W2), 기술(스택:), 모르는 주제는 뺌."""
    names = (name.strip().lstrip("!") for name in raw.split(","))
    return {TOPIC_CODES[name] for name in names if name in TOPIC_CODES}
