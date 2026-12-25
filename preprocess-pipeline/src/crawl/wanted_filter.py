# src/crawl/wanted_filter.py

import re
from enum import Enum
from typing import Any, Dict, List, Optional

DEVELOPMENT_CATEGORY_ID = 518
ALLOWED_LOCATIONS = ("서울", "경기")

_FRONTEND_MOBILE = re.compile(
    r"프론트|front[\s-]?end|퍼블리셔|안드로이드|android|\bios\b|모바일|mobile|앱\s*개발|flutter|react\s*native",
    re.IGNORECASE,
)
_BACKEND = re.compile(
    r"백엔드|백앤드|back[\s-]?end|서버|\bserver\b|풀\s*스[택텍]|full[\s-]?stack", re.IGNORECASE
)
_ALLOWED_NON_DEVELOPMENT = re.compile(
    r"product\s*owner|프로덕트\s*오너|기획|\bpo\b|\bfde\b|forward[\s-]deployed", re.IGNORECASE
)


class FilterReason(str, Enum):
    NOT_DEVELOPMENT = "NOT_DEVELOPMENT"
    FRONTEND_MOBILE_ONLY = "FRONTEND_MOBILE_ONLY"
    LOCATION = "LOCATION"


def first_filter(payload: Dict[str, Any]) -> Optional[FilterReason]:
    """제외 이유를 반환한다. 통과하거나 판단할 정보가 없으면 None."""
    position = payload.get("position") or ""
    if _is_not_development(payload, position):
        return FilterReason.NOT_DEVELOPMENT
    if _is_frontend_mobile_only(_child_tags(payload), position):
        return FilterReason.FRONTEND_MOBILE_ONLY
    if _is_far(payload):
        return FilterReason.LOCATION
    return None


def _is_not_development(payload: Dict[str, Any], position: str) -> bool:
    parent = (payload.get("category_tag") or {}).get("parent_tag") or {}
    parent_id = parent.get("id")
    if parent_id is None or parent_id == DEVELOPMENT_CATEGORY_ID:
        return False
    return _ALLOWED_NON_DEVELOPMENT.search(position) is None


def _is_frontend_mobile_only(tags: List[str], position: str) -> bool:
    if any(_BACKEND.search(text) for text in [position, *tags]):
        return False
    targets = tags or [position]
    return all(_FRONTEND_MOBILE.search(text) for text in targets)


def _is_far(payload: Dict[str, Any]) -> bool:
    location = (payload.get("address") or {}).get("location")
    if not location or payload.get("is_remote_work"):
        return False
    return not location.startswith(ALLOWED_LOCATIONS)


def _child_tags(payload: Dict[str, Any]) -> List[str]:
    tags = (payload.get("category_tag") or {}).get("child_tags") or []
    return [tag["text"] for tag in tags if tag.get("text")]
