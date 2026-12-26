# src/crawl/nps_repository.py
#
# 국민연금 값(NPS)과 그 값으로 계산한 추정값(ESTIMATE) 저장

from typing import Any, Dict, List, NamedTuple, Optional

from crawl.company_repository import (
    MAX_ERROR_LENGTH,
    SOURCE_WANTED,
    save_source_data,
)
from crawl.database import connect

SOURCE_NPS = "NPS"
SOURCE_ESTIMATE = "ESTIMATE"

# 원티드 값이 없으면 같은 회사인지 대조할 수 없음. 모은 회사와 확인 못 한 회사는 30일마다 다시 읽음
_SELECT_TARGETS_SQL = """
SELECT profile.id, profile.name, wanted.payload, nps.payload
  FROM company_profile profile
  JOIN company_source_data wanted
    ON wanted.company_profile_id = profile.id
   AND wanted.source = %s AND wanted.status = 'FETCHED'
  LEFT JOIN company_source_data nps
    ON nps.company_profile_id = profile.id AND nps.source = %s
 WHERE nps.id IS NULL
    OR ((nps.status = 'PENDING'
         OR nps.fetched_at < timezone('Asia/Seoul', now()) - interval '30 days')
        AND (nps.attempt_count < 3
             OR nps.updated_at < timezone('Asia/Seoul', now()) - interval '12 hours'))
 ORDER BY COALESCE(nps.attempt_count, 0), nps.fetched_at NULLS FIRST, profile.id DESC
 LIMIT %s
"""
# 이미 모은 값은 그대로 둠
_NO_MATCH_SQL = """
INSERT INTO company_source_data (company_profile_id, source, status, last_error, fetched_at)
VALUES (%s, %s, 'NO_MATCH', %s, timezone('Asia/Seoul', now()))
ON CONFLICT (company_profile_id, source) DO UPDATE
   SET status = 'NO_MATCH', last_error = EXCLUDED.last_error, attempt_count = 0,
       fetched_at = EXCLUDED.fetched_at, updated_at = timezone('Asia/Seoul', now())
 WHERE company_source_data.status <> 'FETCHED'
"""
# 확인 못 한 이유는 화면에 나가므로 오류 문구로 덮지 않음
_FAILURE_SQL = """
INSERT INTO company_source_data (company_profile_id, source, attempt_count, last_error)
VALUES (%s, %s, 1, %s)
ON CONFLICT (company_profile_id, source) DO UPDATE
   SET attempt_count = company_source_data.attempt_count + 1,
       last_error = CASE WHEN company_source_data.status = 'NO_MATCH'
                         THEN company_source_data.last_error ELSE EXCLUDED.last_error END,
       updated_at = timezone('Asia/Seoul', now())
RETURNING attempt_count
"""


class NpsTarget(NamedTuple):
    profile_id: int
    name: str
    wanted: Dict[str, Any]
    # 앞서 모은 국민연금 값
    stored: Optional[Dict[str, Any]]


def fetch_nps_targets(dsn: str, limit: int) -> List[NpsTarget]:
    """아직 읽지 않은 회사 먼저, 실패한 회사는 뒤로."""
    with connect(dsn) as connection:
        rows = connection.execute(
            _SELECT_TARGETS_SQL, (SOURCE_WANTED, SOURCE_NPS, limit)
        ).fetchall()
        return [NpsTarget(*row) for row in rows]


def save_nps(
    dsn: str,
    profile_id: int,
    payload: Dict[str, Any],
    estimate: Optional[Dict[str, Any]],
) -> None:
    with connect(dsn) as connection:
        save_source_data(connection, profile_id, SOURCE_NPS, payload)
        if estimate is not None:
            save_source_data(connection, profile_id, SOURCE_ESTIMATE, estimate)


def save_nps_no_match(dsn: str, profile_id: int, reason: str) -> None:
    with connect(dsn) as connection:
        connection.execute(_NO_MATCH_SQL, (profile_id, SOURCE_NPS, reason))


def record_nps_failure(dsn: str, profile_id: int, message: str) -> int:
    """이어서 실패한 횟수를 돌려준다."""
    with connect(dsn) as connection:
        row = connection.execute(
            _FAILURE_SQL, (profile_id, SOURCE_NPS, message[:MAX_ERROR_LENGTH])
        ).fetchone()
        return row[0] if row else 0
