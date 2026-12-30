# src/crawl/wanted_filter.py

import re
from enum import Enum
from typing import Any, Dict, List, Optional

DEVELOPMENT_CATEGORY_ID = 518
ALLOWED_LOCATIONS = ("서울", "경기", "판교", "전국")

_FRONTEND_MOBILE = re.compile(
    r"프론트|front[\s-]?end|퍼블리셔|안드로이드|android|\bios\b|모바일|mobile|앱\s*개발|flutter|react\s*native",
    re.IGNORECASE,
)
_BACKEND = re.compile(
    r"백[\s-]?[엔앤]드|back[\s-]?end|서버|\bserver\b|풀\s*스[택텍]|full[\s-]?stack"
    # 영어 문장의 be 와 JavaScript 는 제외
    r"|(?<![a-z])(?-i:BE)(?![a-z])|(?<![a-z])(be\s*/\s*fe|fe\s*/\s*be)(?![a-z])"
    r"|(?<![a-z])(java|spring|node(\.?js)?|nest(\.?js)?)(?![a-z])|\bapi\s*(서버|개발)"
    r"|데이터\s*(엔지니어|분석|사이언)|data\s*(engineer|analyst|scientist)",
    re.IGNORECASE,
)
# 사용자가 고른 직무 (2026-12-26). ID 는 원티드 분류 데이터(static.wanted.co.kr/tags?tags=category)
PLANNING_JOBS = {
    559: "PM·PO",
    565: "서비스 기획자",
    656: "데이터 분석가",
    10809: "AX 컨설턴트",
}
UNINTERESTED_JOBS = {
    672: "하드웨어 엔지니어",
    658: "임베디드 개발자",
    900: "C,C++ 개발자",
    898: "그래픽스 엔지니어",
    10112: "VR 엔지니어",
    896: "영상,음성 엔지니어",
    665: "시스템,네트워크 관리자",
    1026: "기술지원",
    676: "QA,테스트 엔지니어",
    10231: "DBA",
    10230: "ERP전문가",
    10531: "RPA 엔지니어",
    661: ".NET 개발자",
    893: "PHP 개발자",
    894: "루비온레일즈 개발자",
    1027: "블록체인 플랫폼 엔지니어",
    795: "CTO,Chief Technology Officer",
    793: "CIO,Chief Information Officer",
    10536: "테크니컬 라이터",
    10807: "AI 데이터 제작자",
}
# «기획» 단독은 마케팅·광고 기획자까지 통과시킴
_ALLOWED_NON_DEVELOPMENT = re.compile(
    r"product\s*(owner|manager)|프로덕트\s*(오너|매니저)|(서비스|제품|웹|앱|화면)\s*기획"
    r"|\bp[om]\b|\bfde\b|forward[\s-]deployed",
    re.IGNORECASE,
)


class FilterReason(str, Enum):
    NOT_DEVELOPMENT = "NOT_DEVELOPMENT"
    UNINTERESTED_JOB = "UNINTERESTED_JOB"
    FRONTEND_MOBILE_ONLY = "FRONTEND_MOBILE_ONLY"
    LOCATION = "LOCATION"
    EXCLUDED_COMPANY = "EXCLUDED_COMPANY"
    SENIOR_CAREER = "SENIOR_CAREER"


# 최소 요구 연차 기준(사용자 결정 2026-12-30). 목록 URL 의 years 는 바꾸지 않음: 바꾸면 기준선 재생성
SENIOR_MIN_YEARS = 5


def first_filter(payload: Dict[str, Any]) -> Optional[FilterReason]:
    """제외 이유를 반환한다. 통과하거나 판단할 정보가 없으면 None."""
    position = payload.get("position") or ""
    if _is_not_development(payload, position):
        return FilterReason.NOT_DEVELOPMENT
    tags = _child_tags(payload)
    interested = [tag for tag in tags if tag.get("id") not in UNINTERESTED_JOBS]
    if tags and not interested:
        return FilterReason.UNINTERESTED_JOB
    if _is_frontend_mobile_only([tag["text"] for tag in interested], position):
        return FilterReason.FRONTEND_MOBILE_ONLY
    if _is_far(payload):
        return FilterReason.LOCATION
    if _is_senior(payload):
        return FilterReason.SENIOR_CAREER
    return None


def _is_senior(payload: Dict[str, Any]) -> bool:
    min_years = (payload.get("career") or {}).get("annual_from")
    return min_years is not None and min_years >= SENIOR_MIN_YEARS


def _is_not_development(payload: Dict[str, Any], position: str) -> bool:
    parent = (payload.get("category_tag") or {}).get("parent_tag") or {}
    parent_id = parent.get("id")
    if parent_id is None or parent_id == DEVELOPMENT_CATEGORY_ID:
        return False
    if any(tag.get("id") in PLANNING_JOBS for tag in _child_tags(payload)):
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


def _child_tags(payload: Dict[str, Any]) -> List[Dict[str, Any]]:
    tags = (payload.get("category_tag") or {}).get("child_tags") or []
    return [tag for tag in tags if tag.get("text")]
