# src/crawl/wanted_list_parser.py

import re
from dataclasses import dataclass
from typing import List, Optional, Tuple
from urllib.parse import urlparse

from bs4 import BeautifulSoup

from domain.job_platform import JobPlatform

WANTED_BASE_URL = "https://www.wanted.co.kr"
_WANTED_HOSTS = ("www.wanted.co.kr", "wanted.co.kr")

# crawl_candidate 컬럼 길이(V14 마이그레이션)이자 하류 컬럼 길이
# (brand.name VARCHAR(100), jd_summary_processing.command_position_name VARCHAR(255)).
# 이보다 길면 투입 단계에서 실패하므로 여기서 건너뛴다.
MAX_URL_LENGTH = 1000
MAX_BRAND_NAME_LENGTH = 100
MAX_POSITION_NAME_LENGTH = 255

# \d 는 유니코드 숫자까지 받으므로 ASCII 숫자만 쓴다
_JOB_PATH = re.compile(r"^/wd/([0-9]+)/?$")

# 클래스 해시 접미사가 배포마다 바뀌므로 접두 일치로만 찾는다
_POSITION_SELECTOR = '[class*="JobCard_JobCard__body__position"]'
_COMPANY_SELECTOR = '[class*="CompanyNameWithLocationPeriod__company"]'


@dataclass(frozen=True)
class CrawlCandidate:
    url: str
    platform: str
    brand_name: str
    position_name: str


def parse_wanted_list(html: str) -> Tuple[List[CrawlCandidate], int]:
    """
    원티드 목록 페이지 HTML 에서 공고 후보를 추출한다.

    반환: (후보 목록, 건너뛴 카드 수)

    규칙:
    - href 의 쿼리·프래그먼트·끝 슬래시·절대경로는 같은 공고로 정규화한다
    - 회사명·포지션명이 비었거나 출력 불가 문자(제어문자·제로폭 문자)뿐이거나
      컬럼 길이를 넘는 카드는 값을 채우지 않고 건너뛴다
    - 같은 공고 ID 는 유효한 카드 하나만 담는다 (무효 카드가 먼저 나와도 뒤의 유효 카드를 잃지 않는다)
    """
    soup = BeautifulSoup(html, "html.parser")

    candidates: List[CrawlCandidate] = []
    seen_ids = set()
    skipped = 0

    for anchor in soup.select("a[href]"):
        job_id = _job_id_of(anchor.get("href", ""))
        if job_id is None or job_id in seen_ids:
            continue

        position = _text_of(anchor, _POSITION_SELECTOR)
        company = _text_of(anchor, _COMPANY_SELECTOR)
        url = f"{WANTED_BASE_URL}/wd/{job_id}"

        if not _is_valid(url, company, position):
            skipped += 1
            continue

        seen_ids.add(job_id)
        candidates.append(
            CrawlCandidate(
                url=url,
                platform=JobPlatform.WANTED.value,
                brand_name=company,
                position_name=position,
            )
        )

    return candidates, skipped


def _job_id_of(href: str) -> Optional[str]:
    """공고 링크면 선행 0 을 뗀 ID 문자열, 아니면 None."""
    parsed = urlparse(href)
    if parsed.netloc and parsed.netloc not in _WANTED_HOSTS:
        return None

    match = _JOB_PATH.match(parsed.path)
    if match is None:
        return None

    return str(int(match.group(1)))


def _text_of(anchor, selector: str) -> str:
    node = anchor.select_one(selector)
    if node is None:
        return ""
    # 연속 공백·개행을 한 칸으로 정리
    return " ".join(node.get_text().split())


def _is_valid(url: str, company: str, position: str) -> bool:
    return (
        _is_printable_text(company)
        and _is_printable_text(position)
        and len(url) <= MAX_URL_LENGTH
        and len(company) <= MAX_BRAND_NAME_LENGTH
        and len(position) <= MAX_POSITION_NAME_LENGTH
    )


def _is_printable_text(text: str) -> bool:
    # isprintable 은 NUL·제로폭 공백(U+200B) 같은 제어·서식 문자를 거른다
    return bool(text) and text.isprintable()
