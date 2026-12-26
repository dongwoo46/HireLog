# src/crawl/wanted_detail_parser.py

from dataclasses import dataclass
from typing import Any, Dict, Optional, Tuple

from bs4 import BeautifulSoup

from crawl.react_stream import DetailParseError, read_rows, resolve
from crawl.wanted_list_parser import WANTED_BASE_URL

# 2026-12-26 실측 27개. 늘거나 줄면 원티드 구조 변경 신호
KNOWN_PAYLOAD_KEYS = frozenset(
    {
        "additional_apply_type",
        "address",
        "benefits",
        "career",
        "category_tag",
        "close_time",
        "company",
        "confirm_time",
        "due_time",
        "employment_note",
        "employment_type",
        "hidden",
        "hire_rounds",
        "id",
        "intro",
        "is_private",
        "is_remote_work",
        "lang",
        "main_tasks",
        "out_link",
        "position",
        "preferred_languages",
        "preferred_points",
        "requirements",
        "reward",
        "status",
        "visa_information",
    }
)
REQUIRED_TEXT_KEYS = ("position", "main_tasks", "requirements")


@dataclass(frozen=True)
class WantedDetail:
    url: str
    payload: Dict[str, Any]
    skill_tags: Tuple[str, ...]
    company_tags: Tuple[str, ...]
    added_keys: Tuple[str, ...]
    removed_keys: Tuple[str, ...]


def parse_wanted_detail(html: str, job_id: int) -> WantedDetail:
    soup = BeautifulSoup(html, "html.parser")
    rows = read_rows(soup)
    raw = _find_payload(rows, job_id)
    if raw is None:
        raise DetailParseError(f"job payload not found: {job_id}")

    payload = resolve(raw, rows)
    _require_fields(payload)
    keys = set(payload)
    return WantedDetail(
        url=f"{WANTED_BASE_URL}/wd/{job_id}",
        payload=payload,
        skill_tags=_tags_of(soup, "JobSkillTags"),
        company_tags=_tags_of(soup, "CompanyTags"),
        added_keys=tuple(sorted(keys - KNOWN_PAYLOAD_KEYS)),
        removed_keys=tuple(sorted(KNOWN_PAYLOAD_KEYS - keys)),
    )


def _find_payload(rows: Dict[str, Any], job_id: int) -> Optional[Dict[str, Any]]:
    stack = list(rows.values())
    while stack:
        node = stack.pop()
        if isinstance(node, dict):
            if node.get("id") == job_id and "main_tasks" in node:
                return node
            stack.extend(node.values())
        elif isinstance(node, list):
            stack.extend(node)
    return None


def _require_fields(payload: Dict[str, Any]) -> None:
    missing = [key for key in REQUIRED_TEXT_KEYS if not payload.get(key)]
    if not (payload.get("company") or {}).get("company_name"):
        missing.append("company_name")
    if missing:
        raise DetailParseError(f"required fields missing: {', '.join(missing)}")


def _tags_of(soup: BeautifulSoup, kind: str) -> Tuple[str, ...]:
    section = soup.select_one(f'article[class*="{kind}"]')
    if section is None:
        return ()
    if section.select_one('[class*="Dimmed"]'):
        raise DetailParseError(f"tags still loading: {kind}")
    names = (item.get_text(" ", strip=True) for item in section.select("li"))
    return tuple(name for name in names if name)
