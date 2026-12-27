# src/crawl/content_hash.py

import hashlib
import json
from typing import Any, Mapping

# 조회수처럼 볼 때마다 바뀌는 값은 뺌. 본문, 마감일, 경력, 근무지, 원격 여부만 비교. 모집 상태는 마감으로 따로 기록
_COMPARED_KEYS = (
    "intro",
    "main_tasks",
    "requirements",
    "preferred_points",
    "benefits",
    "hire_rounds",
    "due_time",
    "career",
    "address",
    "is_remote_work",
)


def content_hash(payload: Mapping[str, Any]) -> str:
    """다시 읽은 공고의 내용이 바뀌었는지 비교하는 값."""
    compared = {key: payload.get(key) for key in _COMPARED_KEYS}
    canonical = json.dumps(compared, ensure_ascii=False, sort_keys=True)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()
