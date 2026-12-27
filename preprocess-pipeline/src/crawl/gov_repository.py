# src/crawl/gov_repository.py
#
# 정부 출처에서 읽을 회사를 고르고 출처마다 따로 저장

from typing import Any, Dict, List, NamedTuple, Optional

from crawl.company_repository import (
    EXCLUDED_COMPANY_IDS_SQL,
    MAX_ERROR_LENGTH,
    save_source_data,
)
from crawl.database import connect
from crawl.nps_match import with_former_name

SOURCE_NPS = "NPS"
# 국민연금 값으로 계산한 추정값
SOURCE_ESTIMATE = "ESTIMATE"
SOURCE_FSC = "FSC"
SOURCE_DART = "DART"
SOURCE_VENTURE = "VENTURE"

# 대조할 값을 주는 출처를 모은 회사만 고름. 모은 회사와 확인 못 한 회사는 30일마다 다시 읽음
# 회원의 지금 회사. 관리자가 제외했어도 읽고, 먼저 읽음
# 등록보다 먼저 «확인 못 함» 으로 끝난 출처는 30일을 기다리지 않음. 옛 이름을 적은 효과가 바로 나야 함
_SELECT_TARGETS_SQL = f"""
WITH current_company AS (
    SELECT COALESCE(preference.current_company_profile_id, registered.id) AS profile_id,
           max(preference.current_company_registered_at) AS registered_at,
           max(preference.current_company_former_name) AS former_name
      FROM member_job_preference preference
      LEFT JOIN company_profile registered
        ON registered.platform = 'WANTED' AND registered.external_id = preference.current_company_external_id
     GROUP BY 1
)
SELECT profile.id, profile.name, mine.former_name,
       (SELECT jsonb_object_agg(collected.source, collected.payload)
          FROM company_source_data collected
         WHERE collected.company_profile_id = profile.id AND collected.status = 'FETCHED')
  FROM company_profile profile
  JOIN company_source_data basis
    ON basis.company_profile_id = profile.id
   AND basis.source = %s AND basis.status = 'FETCHED'
  LEFT JOIN company_source_data own
    ON own.company_profile_id = profile.id AND own.source = %s
  LEFT JOIN current_company mine ON mine.profile_id = profile.id
 WHERE (own.id IS NULL
    OR ((own.status = 'PENDING'
         OR own.fetched_at < timezone('Asia/Seoul', now()) - interval '30 days'
         OR (own.status = 'NO_MATCH' AND own.fetched_at < mine.registered_at))
        AND (own.attempt_count < 3
             OR own.updated_at < timezone('Asia/Seoul', now()) - interval '12 hours')))
   AND (mine.profile_id IS NOT NULL OR profile.id NOT IN ({EXCLUDED_COMPANY_IDS_SQL}))
 ORDER BY mine.profile_id IS NULL, COALESCE(own.attempt_count, 0), own.fetched_at NULLS FIRST, profile.id DESC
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
# 다른 회사의 값으로 드러남. 화면에 나가지 않게 값도 비움
_WITHDRAW_SQL = """
UPDATE company_source_data
   SET status = 'NO_MATCH', payload = NULL, last_error = %s, attempt_count = 0,
       fetched_at = timezone('Asia/Seoul', now()), updated_at = timezone('Asia/Seoul', now())
 WHERE company_profile_id = %s AND source = %s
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


class GovTarget(NamedTuple):
    profile_id: int
    name: str
    # 앞서 모은 값. 출처 이름으로 찾음
    payloads: Dict[str, Dict[str, Any]]


class Lookup(NamedTuple):
    payload: Optional[Dict[str, Any]] = None
    # 확인하지 못한 이유
    reason: Optional[str] = None
    # 앞서 확인한 회사를 다시 읽음. 새로 확인한 회사로 세지 않음
    unchanged: bool = False
    # payload 로 계산해 다른 출처 이름으로 함께 저장할 값
    derived: Dict[str, Dict[str, Any]] = {}
    # 앞서 저장한 값이 다른 회사의 것으로 드러나 지움. reason 과 함께 씀
    withdrawn: bool = False


def fetch_gov_targets(dsn: str, source: str, basis: str, limit: int) -> List[GovTarget]:
    """아직 읽지 않은 회사 먼저, 실패한 회사는 뒤로."""
    with connect(dsn) as connection:
        rows = connection.execute(
            _SELECT_TARGETS_SQL, (basis, source, limit)
        ).fetchall()
        return [
            GovTarget(profile_id, with_former_name(name, former_name), payloads)
            for profile_id, name, former_name, payloads in rows
        ]


def save_gov_data(
    dsn: str, profile_id: int, payloads: Dict[str, Dict[str, Any]]
) -> None:
    with connect(dsn) as connection:
        for source, payload in payloads.items():
            save_source_data(connection, profile_id, source, payload)


def save_no_match(dsn: str, profile_id: int, source: str, reason: str) -> None:
    with connect(dsn) as connection:
        connection.execute(_NO_MATCH_SQL, (profile_id, source, reason))


def withdraw_gov_data(dsn: str, profile_id: int, source: str, reason: str) -> None:
    with connect(dsn) as connection:
        connection.execute(_WITHDRAW_SQL, (reason, profile_id, source))


def record_gov_failure(dsn: str, profile_id: int, source: str, message: str) -> int:
    """이어서 실패한 횟수를 돌려준다."""
    with connect(dsn) as connection:
        row = connection.execute(
            _FAILURE_SQL, (profile_id, source, message[:MAX_ERROR_LENGTH])
        ).fetchone()
        return row[0] if row else 0
