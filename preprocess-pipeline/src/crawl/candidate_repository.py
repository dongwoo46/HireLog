# src/crawl/candidate_repository.py

import logging
from typing import Any, Dict, List, Set, Tuple

import psycopg
from psycopg.types.json import Jsonb

from crawl.wanted_list_parser import CrawlCandidate

logger = logging.getLogger(__name__)

# url UNIQUE (V14__create_crawl_candidate.sql) 가 중복의 최종 방어선이다.
# status·attempt_count·created_at 은 컬럼 기본값을 쓴다.
_INSERT_SQL = """
INSERT INTO crawl_candidate (url, platform, brand_name, position_name, source_lists)
VALUES (%s, %s, %s, %s, ARRAY[%s]::text[])
ON CONFLICT (url) DO NOTHING
"""

# 목록 첫 수집 때 이미 있던 공고. 충돌해도 목록 이름을 더해야 다음 회차가 기준선을 다시 만들지 않음
_INSERT_BASELINE_SQL = """
INSERT INTO crawl_candidate (url, platform, brand_name, position_name, source_lists, status)
VALUES (%s, %s, %s, %s, ARRAY[%s]::text[], 'BASELINE')
ON CONFLICT (url) DO UPDATE
   SET status = CASE
           WHEN crawl_candidate.status = 'PENDING' AND crawl_candidate.source_lists IS NULL
           THEN 'BASELINE' ELSE crawl_candidate.status END,
       source_lists = CASE
           WHEN crawl_candidate.source_lists @> EXCLUDED.source_lists
           THEN crawl_candidate.source_lists
           ELSE crawl_candidate.source_lists || EXCLUDED.source_lists END,
       updated_at = CURRENT_TIMESTAMP
"""

# 내려간 공고(404·410)만 포기. 파서 오류나 접속 장애로 포기하면 고친 뒤에도 공고를 잃음
MAX_GONE_ATTEMPTS = 3
_SELECT_LISTS_SQL = (
    "SELECT DISTINCT unnest(source_lists) FROM crawl_candidate"
    " WHERE source_lists IS NOT NULL"
)
# 계속 실패하는 공고가 새 공고의 자리를 차지하지 않게 실패가 적은 순
_SELECT_DETAIL_TARGETS_SQL = """
SELECT url FROM crawl_candidate
 WHERE status = 'PENDING' AND source_lists IS NOT NULL AND detail IS NULL
 ORDER BY attempt_count, id LIMIT %s
"""
# attempt_count 는 Spring 저장 단계와 함께 쓰므로 상세 저장에 성공하면 0 으로 초기화
_SAVE_DETAIL_SQL = """
UPDATE crawl_candidate
   SET detail = %s, detail_fetched_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP,
       attempt_count = 0, last_error = NULL
 WHERE url = %s AND status = 'PENDING' AND detail IS NULL
"""
_EXCLUDE_SQL = """
UPDATE crawl_candidate
   SET status = 'EXCLUDED', filter_reason = %s,
       detail_fetched_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
 WHERE url = %s AND status = 'PENDING' AND detail IS NULL
"""
_DETAIL_FAILURE_SQL = """
UPDATE crawl_candidate
   SET attempt_count = attempt_count + 1, gone_count = gone_count + %s,
       last_error = %s, updated_at = CURRENT_TIMESTAMP
 WHERE url = %s AND status = 'PENDING' AND detail IS NULL
"""
_GIVE_UP_GONE_SQL = """
UPDATE crawl_candidate
   SET status = 'FAILED', updated_at = CURRENT_TIMESTAMP
 WHERE url = ANY(%s) AND status = 'PENDING' AND detail IS NULL AND gone_count >= %s
"""
_MAX_ERROR_LENGTH = 500

# 이미 본 URL 판정용. 최신순 목록이라 최근 것만 있으면 충분하고, 조회량에 상한을 둔다
_KNOWN_URLS_LIMIT = 5000
_SELECT_KNOWN_SQL = (
    "SELECT url FROM crawl_candidate WHERE platform = %s ORDER BY id DESC LIMIT %s"
)
# 기준선은 언제 저장됐든 옛 공고. 빼면 빈 구간을 지나 옛 공고까지 새 공고로 저장됨
_SELECT_KNOWN_UNTIL_SQL = """
SELECT url FROM crawl_candidate
 WHERE platform = %s AND (id <= %s OR status = 'BASELINE') ORDER BY id DESC LIMIT %s
"""
# DB 가 응답하지 않을 때 스케줄러가 영원히 기다리지 않게 한다
_CONNECT_TIMEOUT_SECONDS = 10


def fetch_known_urls(dsn: str, platform: str) -> Set[str]:
    """해당 플랫폼의 최근 후보 URL 집합. 수집 전에 DB 연결을 확인하는 효과도 있다."""
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        with connection.cursor() as cursor:
            cursor.execute(_SELECT_KNOWN_SQL, (platform, _KNOWN_URLS_LIMIT))
            return {row[0] for row in cursor.fetchall()}


def fetch_known_urls_until(dsn: str, platform: str, candidate_id: int) -> Set[str]:
    """그 번호까지 저장된 후보와 기준선의 URL. 덜 읽은 회차가 저장한 공고에서 멈추지 않게 한다."""
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        rows = connection.execute(
            _SELECT_KNOWN_UNTIL_SQL, (platform, candidate_id, _KNOWN_URLS_LIMIT)
        ).fetchall()
        return {row[0] for row in rows}


def fetch_initialized_lists(dsn: str) -> Set[str]:
    """기준선을 이미 만든 수집 목록."""
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        return {row[0] for row in connection.execute(_SELECT_LISTS_SQL).fetchall()}


def fetch_detail_targets(dsn: str, limit: int) -> List[str]:
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        rows = connection.execute(_SELECT_DETAIL_TARGETS_SQL, (limit,)).fetchall()
        return [row[0] for row in rows]


def save_detail(dsn: str, url: str, detail: Dict[str, Any]) -> None:
    _execute(dsn, _SAVE_DETAIL_SQL, (Jsonb(detail), url))


def exclude_candidate(dsn: str, url: str, reason: str) -> None:
    _execute(dsn, _EXCLUDE_SQL, (reason, url))


def record_detail_failure(dsn: str, url: str, message: str, gone: bool = False) -> None:
    _execute(dsn, _DETAIL_FAILURE_SQL, (int(gone), message[:_MAX_ERROR_LENGTH], url))


def give_up_gone(dsn: str, urls: List[str]) -> None:
    """내려간 공고 중 정해진 횟수만큼 확인한 것을 포기한다."""
    _execute(dsn, _GIVE_UP_GONE_SQL, (urls, MAX_GONE_ATTEMPTS))


def _execute(dsn: str, sql: str, params: Tuple[Any, ...]) -> None:
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        connection.execute(sql, params)


def insert_candidates(
    dsn: str, candidates: List[CrawlCandidate], source_list: str, baseline: bool
) -> int:
    """
    후보를 저장하고 반영된 건수를 반환한다.

    - 새 공고는 이미 있는 URL 을 건너뛴다 (ON CONFLICT DO NOTHING)
    - 기준선은 상세 수집 대상에서 빠지고, 이미 있는 URL 에는 목록 이름만 더한다
    - 전체를 한 트랜잭션으로 커밋한다
    """
    inserted = 0

    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        with connection.cursor() as cursor:
            for candidate in candidates:
                cursor.execute(
                    _INSERT_BASELINE_SQL if baseline else _INSERT_SQL,
                    (
                        candidate.url,
                        candidate.platform,
                        candidate.brand_name,
                        candidate.position_name,
                        source_list,
                    ),
                )
                inserted += cursor.rowcount

    logger.info(
        "[CRAWL_CANDIDATE_INSERTED]",
        extra={
            "source_list": source_list,
            "baseline": baseline,
            "total": len(candidates),
            "inserted": inserted,
            "duplicate": len(candidates) - inserted,
        },
    )
    return inserted
