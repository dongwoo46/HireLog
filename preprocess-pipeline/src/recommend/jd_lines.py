# src/recommend/jd_lines.py

import re
from typing import List, Optional

_BULLETS = re.compile(r"^[\s•\-*·ㆍ■●▪✓–>#|]+")
# 이보다 짧은 줄은 «주요업무» 같은 소제목. 글머리 기호가 붙은 짧은 줄은 자격의 1.9%, 업무의 1.1%이고
# 대부분 «학력 무관», «경력 3년 이상» 이라 함께 버림. 이 때문에 제목으로 바뀐 공고는 790건 중 1건(26-12-27)
_MIN_LENGTH = 12


def split_lines(text: Optional[str], title: str) -> List[str]:
    """업무나 자격 요건을 비교할 줄로 나눔. 쓸 줄이 없으면 공고 제목 한 줄."""
    # splitlines 는 본문 안의 U+2028 에서도 자름
    lines = [_BULLETS.sub("", line).strip() for line in (text or "").split("\n")]
    return [line for line in lines if len(line) >= _MIN_LENGTH] or [title]
