# src/recommend/jd_lines.py

import re
from typing import List, Optional

_BULLETS = re.compile(r"^[\s•\-*·ㆍ■●▪✓–>#|]+")
# 이보다 짧은 줄은 «주요업무» 같은 소제목
_MIN_LENGTH = 12


def split_lines(text: Optional[str], title: str) -> List[str]:
    """업무나 자격 요건을 비교할 줄로 나눔. 쓸 줄이 없으면 공고 제목 한 줄."""
    # splitlines 는 본문 안의 U+2028 에서도 자름
    lines = [_BULLETS.sub("", line).strip() for line in (text or "").split("\n")]
    return [line for line in lines if len(line) >= _MIN_LENGTH] or [title]
