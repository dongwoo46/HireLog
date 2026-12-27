# src/recommend/posting_text.py
#
# 공고 글에 적힌 사실 찾기. 적지 않은 것은 «아님» 이 아니라 모름

import re
from typing import NamedTuple, Optional

_UNITS = {"만": 10**4, "백만": 10**6, "천만": 10**7, "억": 10**8}
_NUMBER = r"(\d[\d,]*(?:\.\d+)?)\s*(백만|천만|만|억)"
_PEOPLE = r"(?:MAU|DAU|WAU|회원|사용자|유저|이용자|가입자|다운로드)"
# «거래액 100억» 처럼 사람 수가 아닌 숫자를 빼려고 사람을 뜻하는 낱말이나 «명» 이 붙은 것만 읽음
_USERS = (
    re.compile(rf"{_PEOPLE}[^\d\n]{{0,8}}{_NUMBER}", re.IGNORECASE),
    re.compile(rf"{_NUMBER}\s*(?:\+|여)?\s*(?:명|{_PEOPLE})", re.IGNORECASE),
)
# 이보다 크면 잘못 읽은 값
_MAX_USERS = 10**10

_SENIOR = re.compile(
    r"시니어|리드(?!\s*타임)|팀장|파트장|\b(?:senior|lead|head|staff|principal)\b",
    re.IGNORECASE,
)
_AWARD = re.compile(
    r"(?:업계|국내|시장|점유율|부문|분야)[^\n]{0,6}1위|1위\s*(?:서비스|앱|기업|플랫폼)|유니콘|포브스|Forbes"
)
# 뒤에 부정하는 말이 오면 적힌 것이 아님
_NOT = r"(?![^\n]{0,8}(?:불가|없음|어려|지양))"
_REMOTE = re.compile(rf"(?:재택|원격\s*근무|리모트|\bremote\b){_NOT}", re.IGNORECASE)
_FLEXIBLE = re.compile(
    r"유연\s*근무|시차\s*출퇴근|자율\s*출퇴근|선택적?\s*근로|탄력\s*근무|유연\s*출퇴근"
)
_BONUS = re.compile(r"성과급|인센티브|보너스")
_STOCK = re.compile(r"스톡\s*옵션|스탁\s*옵션|stock\s*option|\bRSU\b", re.IGNORECASE)
_CULTURE = {
    "codeReview": re.compile(r"코드\s*리뷰|code\s*review", re.IGNORECASE),
    "testing": re.compile(
        r"테스트\s*코드|단위\s*테스트|테스트\s*자동화|\bTDD\b|unit\s*test",
        re.IGNORECASE,
    ),
    "techBlog": re.compile(r"기술\s*블로그|tech\s*blog", re.IGNORECASE),
    "education": re.compile(r"교육비|도서\s*(?:구입|구매|비)|자기\s*계발|학습\s*지원"),
}


class TextFacts(NamedTuple):
    users: Optional[int]
    is_senior: bool
    has_award: bool
    is_remote: bool
    is_flexible: bool
    has_bonus: bool
    has_stock: bool
    # 적혀 있는 개발 문화의 이름
    culture: tuple[str, ...]


def read_facts(title: str, text: str) -> TextFacts:
    return TextFacts(
        users=read_users(text),
        is_senior=bool(_SENIOR.search(title)),
        has_award=bool(_AWARD.search(text)),
        is_remote=bool(_REMOTE.search(text)),
        is_flexible=bool(_FLEXIBLE.search(text)),
        has_bonus=bool(_BONUS.search(text)),
        has_stock=bool(_STOCK.search(text)),
        culture=tuple(
            name for name, pattern in _CULTURE.items() if pattern.search(text)
        ),
    )


def read_users(text: str) -> Optional[int]:
    """글에 적힌 가장 큰 이용자 수. 없으면 None."""
    found = [
        _to_number(*match.groups())
        for pattern in _USERS
        for match in pattern.finditer(text)
    ]
    return max((users for users in found if 0 < users <= _MAX_USERS), default=None)


def _to_number(digits: str, unit: str) -> int:
    return round(float(digits.replace(",", "")) * _UNITS[unit])
