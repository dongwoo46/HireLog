# src/recommend/posting_text.py
#
# 공고 글에 적힌 사실 찾기. 적지 않은 것은 «아님» 이 아니라 모름

import re
from typing import NamedTuple, Optional

_UNITS = {"": 1, "만": 10**4, "백만": 10**6, "천만": 10**7, "억": 10**8}
# 숫자 가운데에서 시작하지 않고 자릿수를 묶음. 풀어 두면 숫자나 공백만 긴 글에서 시간이 제곱으로 늘어남
_START = r"(?<![\d,.])"
_NUMBER = (
    rf"{_START}(\d[\d,]{{0,14}}(?:\.\d{{1,3}})?)\s{{0,2}}(백만|천만|만|억)"
    r"(?:\s{0,2}(\d[\d,]{0,5})\s{0,2}(백만|천만|만))?"
)
_PEOPLE = r"(?:MAU|DAU|WAU|회원|사용자|유저|이용자|가입자|다운로드)"
# «1억 5천만 원», «3만 5천원» 처럼 이어 적은 뒤에 단위가 와도 돈
_NOT_MONEY = (
    r"(?!(?:\s{0,2}\d[\d,]{0,5}\s{0,2}(?:백만|천만|만|천|백))?"
    r"\s{0,2}(?:여\s{0,2})?(?:원|달러|불|포인트|개사|곳))"
)
_NOT_STAFF = r"(?<!직원)(?<!직원 )(?<!직원수)(?<!직원수 )(?<!직원 수 )(?<!인원 )"
# «거래액 100억» 처럼 사람 수가 아닌 숫자를 빼려고 사람을 뜻하는 낱말이나 «명» 이 붙은 것만 읽음
_USERS = (
    re.compile(rf"{_PEOPLE}[^\d\n]{{0,8}}{_NUMBER}{_NOT_MONEY}", re.IGNORECASE),
    re.compile(
        rf"{_NOT_STAFF}{_NUMBER}\s{{0,2}}[+여]?\s{{0,2}}(?:명|{_PEOPLE})",
        re.IGNORECASE,
    ),
    # «사용자 10명 인터뷰» 를 빼려고 쉼표가 있는 큰 수만
    re.compile(
        rf"{_PEOPLE}[^\d\n]{{0,8}}{_START}(\d{{1,3}}(?:,\d{{3}}){{1,3}})()()()\s{{0,2}}명",
        re.IGNORECASE,
    ),
)
# 이보다 크면 잘못 읽은 값
_MAX_USERS = 10**10

# «하이브리드», «스마트그리드», «솔리드» 와 «리드 타임», «리드 제너레이션» 은 직급이 아님
_SENIOR = re.compile(
    r"시니어|(?<![브그솔])리드(?!\s*(?:타임|제너))|팀장|파트장"
    r"|\b(?:senior|lead(?!\s*(?:time|generation))|head|staff|principal)\b",
    re.IGNORECASE,
)
# 이루지 않은 목표
_NOT_YET = r"(?![^\n,.]{0,14}(?:향한|향해|향하|목표|꿈|도약|되기|가는|위해))"
_AWARD = re.compile(
    rf"(?:업계|국내|시장|점유율|부문|분야)[^\n]{{0,6}}1위{_NOT_YET}"
    rf"|1위\s{{0,2}}(?:서비스|앱|기업|플랫폼){_NOT_YET}"
    # 지원자의 수상 경험, 사내 포상, 물 위를 뜻하는 말은 뺌
    r"|(?<!동료상 )(?<!사원상 )수상"
    r"(?!\s{0,2}(?:경험|이력|(?:경력|실적)(?:이|자|\s?우대)|자|하신|태양광|레저|스포츠))"
    # «수상한 거래», «우수상품», «특수상황»
    r"(?![한품황태])"
    r"|어워드"
    # «고객 대상», «모집 대상» 이 아닌 상 이름
    r"|(?:대회|공모전|창업공모|특허)\s?대상(?=\s?(?:[(,]|$))"
    r"|유니콘[^\n]{0,10}(?:선정|등극|이\s된|육성사업)|포브스|Forbes",
    re.MULTILINE,
)
# 뒤에 부정하는 말이 오면 적힌 것이 아님. «재택 제한 없음» 은 부정이 아니고, 쉼표 뒤나 괄호 안은 다른 이야기
_NOT = (
    r"(?![^\n,.·/(]{0,16}(?:불가|(?<!제한 )(?<!제한)없(?!이|는)|어려|지양|하지\s?않))"
)
_REMOTE = re.compile(
    rf"(?:재택|원격\s{{0,2}}근무|리모트|\bremote\b){_NOT}", re.IGNORECASE
)
_FLEXIBLE = re.compile(
    r"(?:유연\s{0,2}근무|시차\s{0,2}출퇴근|자율\s{0,2}출퇴근|선택적?\s{0,2}근로"
    rf"|탄력\s{{0,2}}근무|유연\s{{0,2}}출퇴근){_NOT}"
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


def _to_number(digits: str, unit: str, more: str, more_unit: str) -> int:
    """«1억 5천만» 처럼 이어 적은 수는 더함."""
    return _amount(digits, unit) + (_amount(more, more_unit) if more else 0)


def _amount(digits: str, unit: str) -> int:
    return round(float(digits.replace(",", "")) * _UNITS[unit])
