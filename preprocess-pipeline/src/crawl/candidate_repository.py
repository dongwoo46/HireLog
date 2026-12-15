# src/crawl/candidate_repository.py

import logging
from typing import List

import psycopg

from crawl.wanted_list_parser import CrawlCandidate

logger = logging.getLogger(__name__)

# url UNIQUE (V14__create_crawl_candidate.sql) 가 중복의 최종 방어선이다.
# status·attempt_count·created_at 은 컬럼 기본값을 쓴다.
_INSERT_SQL = """
INSERT INTO crawl_candidate (url, platform, brand_name, position_name)
VALUES (%s, %s, %s, %s)
ON CONFLICT (url) DO NOTHING
"""


def insert_candidates(dsn: str, candidates: List[CrawlCandidate]) -> int:
    """
    후보를 저장하고 새로 들어간 건수를 반환한다.

    - 이미 있는 URL 은 건너뛴다 (ON CONFLICT DO NOTHING)
    - 전체를 한 트랜잭션으로 커밋한다
    """
    inserted = 0

    with psycopg.connect(dsn) as connection:
        with connection.cursor() as cursor:
            for candidate in candidates:
                cursor.execute(
                    _INSERT_SQL,
                    (
                        candidate.url,
                        candidate.platform,
                        candidate.brand_name,
                        candidate.position_name,
                    ),
                )
                inserted += cursor.rowcount

    logger.info(
        "[CRAWL_CANDIDATE_INSERTED] total=%d, inserted=%d, duplicate=%d",
        len(candidates),
        inserted,
        len(candidates) - inserted,
    )
    return inserted
