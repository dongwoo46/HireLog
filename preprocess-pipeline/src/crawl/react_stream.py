# src/crawl/react_stream.py
#
# 원티드 페이지에 내장된 React 데이터 스트림 읽기

import json
import re
from typing import Any, Dict, Iterator, Tuple, Union

from bs4 import BeautifulSoup

_PUSH = re.compile(r"^\s*self\.__next_f\.push\((\[1,.*\])\)\s*;?\s*$", re.DOTALL)
_ROW_HEAD = re.compile(rb"([0-9a-f]*):")
_TEXT_HEAD = re.compile(rb"T([0-9a-f]+),")
# 모듈 선언(I[...])과 힌트(HL[...]) 행은 공고 데이터가 아님
_JSON_STARTS = (b"[", b"{", b'"')
# $48 은 행 전체, $48:3:address 는 행 안쪽 값
_REFERENCE = re.compile(r"\$([0-9a-f]+)((?::[^\s:]+)*)")
# $L77, $@5, $D2026-... 처럼 값으로 풀 수 없는 React 표시
_UNSUPPORTED_REFERENCE = re.compile(r"\$[@A-Z]\S*")
_ELEMENT_INDEX = {"type": 1, "key": 2, "props": 3}


class DetailParseError(Exception):
    """공고·회사 페이지에서 데이터를 온전히 꺼내지 못한 경우."""


def read_rows(soup: BeautifulSoup) -> Dict[str, Any]:
    """행 번호별 값. 다른 행을 가리키는 참조는 resolve 로 푼다."""
    return dict(_rows(_stream_of(soup)))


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


def resolve(node: Any, rows: Dict[str, Any]) -> Any:
    if isinstance(node, dict):
        return {key: resolve(value, rows) for key, value in node.items()}
    if isinstance(node, list):
        return [resolve(value, rows) for value in node]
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
        if _UNSUPPORTED_REFERENCE.fullmatch(text):
            raise DetailParseError(f"unresolved reference: {text}")
        return text
    try:
        value = rows[reference.group(1)]
        for key in reference.group(2).split(":")[1:]:
            value = _child_of(value, key)
    except (LookupError, TypeError, ValueError) as exc:
        raise DetailParseError(f"unresolved reference: {text}") from exc
    # 글 행은 이미 완성된 글이라 $ 로 시작해도 다시 풀지 않음
    return value if isinstance(value, str) else resolve(value, rows)


def _child_of(node: Any, key: str) -> Any:
    if isinstance(node, list):
        is_element = bool(node) and node[0] == "$"
        return node[_ELEMENT_INDEX[key] if is_element and key in _ELEMENT_INDEX else int(key)]
    return node[key]
