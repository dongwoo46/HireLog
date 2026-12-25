# src/crawl/wanted_detail_parser.py

import json
import re
from dataclasses import dataclass
from typing import Any, Dict, Iterator, Optional, Tuple, Union

from bs4 import BeautifulSoup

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

_PUSH = re.compile(r"^\s*self\.__next_f\.push\((\[1,.*\])\)\s*;?\s*$", re.DOTALL)
_ROW_HEAD = re.compile(rb"([0-9a-f]*):")
_TEXT_HEAD = re.compile(rb"T([0-9a-f]+),")
# 모듈 선언(I[...])과 힌트(HL[...]) 행은 공고 데이터가 아님
_JSON_STARTS = (b"[", b"{", b'"')
_REFERENCE = re.compile(r"\$([0-9a-f]+)")


class DetailParseError(Exception):
    """상세 페이지에서 공고 데이터를 온전히 꺼내지 못한 경우."""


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
    rows = dict(_rows(_stream_of(soup)))
    raw = _find_payload(rows, job_id)
    if raw is None:
        raise DetailParseError(f"job payload not found: {job_id}")

    payload = _resolve(raw, rows)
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


def _stream_of(soup: BeautifulSoup) -> bytes:
    chunks = []
    for script in soup.find_all("script"):
        match = _PUSH.match(script.string or "")
        if match:
            chunks.append(_parse_json("script", match.group(1))[1])
    return "".join(chunks).encode()


def _rows(stream: bytes) -> Iterator[Tuple[str, Any]]:
    """React 스트림을 (행 번호, 값)으로 나눈다. 글 행의 길이는 문자 수가 아니라 바이트 수."""
    position = 0
    while position < len(stream):
        head = _ROW_HEAD.match(stream, position)
        if head is None:
            position = _next_line(stream, position)
            continue

        key = head.group(1).decode()
        text = _TEXT_HEAD.match(stream, head.end())
        if text:
            position = text.end() + int(text.group(1), 16)
            yield key, stream[text.end() : position].decode()
            continue

        position = _next_line(stream, head.end())
        raw = stream[head.end() : position]
        if raw.startswith(_JSON_STARTS):
            yield key, _parse_json(key, raw)


def _next_line(stream: bytes, start: int) -> int:
    end = stream.find(b"\n", start)
    return len(stream) if end < 0 else end + 1


def _parse_json(key: str, raw: Union[str, bytes]) -> Any:
    try:
        return json.loads(raw)
    except ValueError as exc:
        raise DetailParseError(f"broken stream row: {key}") from exc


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


def _resolve(node: Any, rows: Dict[str, Any]) -> Any:
    if isinstance(node, dict):
        return {key: _resolve(value, rows) for key, value in node.items()}
    if isinstance(node, list):
        return [_resolve(value, rows) for value in node]
    if isinstance(node, str):
        return _resolve_text(node, rows)
    return node


def _resolve_text(text: str, rows: Dict[str, Any]) -> Any:
    if text == "$undefined":
        return None
    # React 는 $ 로 시작하는 실제 글을 $$ 로 적음
    if text.startswith("$$"):
        return text[1:]
    reference = _REFERENCE.fullmatch(text)
    if reference is None:
        return text
    if reference.group(1) not in rows:
        raise DetailParseError(f"unresolved reference: {text}")
    return rows[reference.group(1)]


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
