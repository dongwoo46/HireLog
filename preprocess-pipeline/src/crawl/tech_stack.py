# src/crawl/tech_stack.py

import re
from functools import lru_cache
from typing import Any, Dict, List, Mapping, Sequence, Set, Tuple

from common.vocab.loader import load_skill_alias, load_skill_vocab

SECTIONS = ("main_tasks", "requirements", "preferred_points")
TAG_SECTION = "skill_tags"

# 일반 단어와 겹쳐 대소문자를 지킨 표기만 인정. 소문자로는 «R&D», «go to market» 까지 걸림
_CASE_SENSITIVE = {"c": "C", "r": "R", "go": "Go"}


def extract_tech_stack(
    payload: Mapping[str, Any], skill_tags: Sequence[str]
) -> List[Dict[str, Any]]:
    """기술 이름과 그 기술이 나온 구역. 이름은 사전의 대표 표기(소문자)로 합친다."""
    found: Dict[str, List[str]] = {}
    alias = load_skill_alias()
    for tag in skill_tags:
        name = tag.lower().strip()
        _add(found, alias.get(name, name), TAG_SECTION)
    for section in SECTIONS:
        for name in find_techs(payload.get(section) or ""):
            _add(found, name, section)
    return [{"name": name, "sections": found[name]} for name in sorted(found)]


def tech_names() -> Set[str]:
    """기술 사전의 대표 표기."""
    return {name for name, _ in _patterns()}


def find_techs(text: str) -> Set[str]:
    """글에 나온 기술의 대표 표기."""
    return {name for name, pattern in _patterns() if pattern.search(text)}


def _add(found: Dict[str, List[str]], name: str, section: str) -> None:
    sections = found.setdefault(name, [])
    if section not in sections:
        sections.append(section)


@lru_cache(maxsize=1)
def _patterns() -> Tuple[Tuple[str, "re.Pattern[str]"], ...]:
    alias = load_skill_alias()
    terms = {
        skill: alias.get(skill, skill)
        for skills in load_skill_vocab().values()
        for skill in skills
    }
    terms.update(alias)
    return tuple((name, _pattern(term)) for term, name in terms.items())


def _pattern(term: str) -> "re.Pattern[str]":
    exact = _CASE_SENSITIVE.get(term)
    if exact:
        # 한글이 바로 붙은 «C레벨» 제외
        return re.compile(rf"(?<![\w&+#.-]){exact}(?![\w&+#-])")
    # \b 는 한글 조사도 글자로 보아 «Python을» 을 놓침
    return re.compile(
        rf"(?<![A-Za-z0-9+#.]){re.escape(term)}(?![A-Za-z0-9+#])", re.IGNORECASE
    )
