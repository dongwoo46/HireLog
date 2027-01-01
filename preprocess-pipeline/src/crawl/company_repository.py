# src/crawl/company_repository.py
#
# 회사 정보(company_profile, company_source_data) 저장

from typing import Any, Dict, List, NamedTuple, Set

import psycopg
from psycopg.types.json import Jsonb

from crawl.candidate_repository import MAX_GONE_ATTEMPTS
from crawl.database import connect
from domain.job_platform import JobPlatform

SOURCE_WANTED = "WANTED"
MAX_ERROR_LENGTH = 500

# 관리자가 공고 저장 단계에서 «제외» 를 고른 회사의 번호. 일반 회원의 제외는 자기 목록에서만 숨김
EXCLUDED_COMPANY_IDS_SQL = """
SELECT interest.company_profile_id
  FROM member_company_interest interest
  JOIN member ON member.id = interest.member_id
 WHERE interest.level = 'EXCLUDED' AND member.role = 'ADMIN'
"""
_SELECT_EXCLUDED_SQL = f"""
SELECT external_id FROM company_profile
 WHERE platform = %s AND id IN ({EXCLUDED_COMPANY_IDS_SQL})
"""

# 1차 필터를 통과한 공고(detail 이 있는 행)의 회사와 회원이 등록한 지금 회사(원티드 번호). 등록한 회사가 먼저
# 이미 모은 회사는 다시 읽지 않음(사용자 결정 2026-12-27)
# 세 번 실패한 회사는 12시간마다 재시도. 매시간 같은 페이지를 두드리지 않기 위함
_SELECT_TARGETS_SQL = """
WITH posted AS (
    SELECT detail #>> '{payload,company,company_id}' AS external_id,
           (array_agg(brand_name ORDER BY id DESC))[1] AS name,
           max(id) AS latest_id
      FROM crawl_candidate
     WHERE platform = %s AND detail IS NOT NULL
     GROUP BY 1
), registered AS (
    SELECT DISTINCT current_company_external_id AS external_id
      FROM member_job_preference
     WHERE current_company_external_id IS NOT NULL AND current_company_workplace IS NULL
     UNION
    -- 회사 목록에서 추가한 회사(CompanyAddJdbcAdapter)
    SELECT added.external_id
      FROM company_profile added
      JOIN company_source_data chosen ON chosen.company_profile_id = added.id
     WHERE added.platform = 'WANTED' AND (chosen.source = 'CHOSEN'
            -- 주소만으로 추가한 회사. 공고 회사의 실패 행은 순서를 앞당기지 않게 제외
            OR (chosen.source = 'WANTED'
                AND added.external_id NOT IN (SELECT external_id FROM posted WHERE external_id IS NOT NULL)))
), wanted AS (
    SELECT external_id, COALESCE(posted.name, '') AS name, posted.latest_id,
           registered.external_id IS NOT NULL AS is_registered
      FROM posted
      FULL JOIN registered USING (external_id)
)
SELECT wanted.external_id, wanted.name
  FROM wanted
  LEFT JOIN company_profile profile
    ON profile.platform = %s AND profile.external_id = wanted.external_id
  LEFT JOIN company_source_data data
    ON data.company_profile_id = profile.id AND data.source = %s
 WHERE wanted.external_id ~ '^[0-9]+$'
   AND (data.id IS NULL
        OR (data.status = 'PENDING'
            AND (data.attempt_count < 3
                 OR data.updated_at < timezone('Asia/Seoul', now()) - interval '12 hours')))
 ORDER BY wanted.is_registered DESC, COALESCE(data.attempt_count, 0), wanted.latest_id DESC NULLS LAST
 LIMIT %s
"""
_UPSERT_PROFILE_SQL = """
INSERT INTO company_profile (platform, external_id, name) VALUES (%s, %s, %s)
ON CONFLICT (platform, external_id) DO UPDATE
   SET name = COALESCE(NULLIF(EXCLUDED.name, ''), company_profile.name)
RETURNING id
"""
_SAVE_SQL = """
INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)
VALUES (%s, %s, 'FETCHED', %s, timezone('Asia/Seoul', now()))
ON CONFLICT (company_profile_id, source) DO UPDATE
   SET status = 'FETCHED', payload = EXCLUDED.payload, fetched_at = EXCLUDED.fetched_at,
       attempt_count = 0, gone_count = 0, last_error = NULL,
       updated_at = timezone('Asia/Seoul', now())
"""
_FAILURE_SQL = """
INSERT INTO company_source_data (company_profile_id, source, attempt_count, gone_count, last_error)
VALUES (%s, %s, 1, %s, %s)
ON CONFLICT (company_profile_id, source) DO UPDATE
   SET attempt_count = company_source_data.attempt_count + 1,
       gone_count = company_source_data.gone_count + EXCLUDED.gone_count,
       last_error = EXCLUDED.last_error, updated_at = timezone('Asia/Seoul', now())
 WHERE company_source_data.status = 'PENDING'
RETURNING attempt_count
"""
_GIVE_UP_SQL = """
UPDATE company_source_data data
   SET status = 'GONE', updated_at = timezone('Asia/Seoul', now())
  FROM company_profile profile
 WHERE profile.id = data.company_profile_id AND profile.platform = %s
   AND profile.external_id = ANY(%s)
   AND data.source = %s AND data.status = 'PENDING' AND data.gone_count >= %s
"""


class CompanyTarget(NamedTuple):
    external_id: str
    name: str


def fetch_excluded_companies(dsn: str) -> Set[str]:
    """관리자가 제외한 회사의 원티드 회사 번호."""
    with connect(dsn) as connection:
        rows = connection.execute(
            _SELECT_EXCLUDED_SQL, (JobPlatform.WANTED.value,)
        ).fetchall()
        return {row[0] for row in rows}


def fetch_company_targets(dsn: str, limit: int) -> List[CompanyTarget]:
    """아직 모으지 않은 회사. 등록한 회사, 최근 공고의 회사 순서. 실패한 회사는 뒤로."""
    platform = JobPlatform.WANTED.value
    with connect(dsn) as connection:
        rows = connection.execute(
            _SELECT_TARGETS_SQL, (platform, platform, SOURCE_WANTED, limit)
        ).fetchall()
        return [CompanyTarget(*row) for row in rows]


def save_company(dsn: str, target: CompanyTarget, payload: Dict[str, Any]) -> None:
    with connect(dsn) as connection:
        profile_id = _upsert_profile(connection, target)
        save_source_data(connection, profile_id, SOURCE_WANTED, payload)


def save_source_data(
    connection: psycopg.Connection,
    profile_id: int,
    source: str,
    payload: Dict[str, Any],
) -> None:
    connection.execute(_SAVE_SQL, (profile_id, source, Jsonb(payload)))


def record_company_failure(
    dsn: str, target: CompanyTarget, message: str, gone: bool
) -> int:
    """이어서 실패한 횟수를 돌려준다. 이미 모은 회사면 기록하지 않고 0."""
    with connect(dsn) as connection:
        profile_id = _upsert_profile(connection, target)
        row = connection.execute(
            _FAILURE_SQL,
            (profile_id, SOURCE_WANTED, int(gone), message[:MAX_ERROR_LENGTH]),
        ).fetchone()
        return row[0] if row else 0


def give_up_gone_companies(dsn: str, external_ids: List[str]) -> None:
    """사라진 회사 페이지 중 정해진 횟수만큼 확인한 것을 포기한다."""
    with connect(dsn) as connection:
        connection.execute(
            _GIVE_UP_SQL,
            (JobPlatform.WANTED.value, external_ids, SOURCE_WANTED, MAX_GONE_ATTEMPTS),
        )


def _upsert_profile(connection, target: CompanyTarget) -> int:
    return connection.execute(
        _UPSERT_PROFILE_SQL,
        (JobPlatform.WANTED.value, target.external_id, target.name),
    ).fetchone()[0]
