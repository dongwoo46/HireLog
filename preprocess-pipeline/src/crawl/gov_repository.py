# src/crawl/gov_repository.py
#
# 정부 출처에서 읽을 회사를 고르고 출처마다 따로 저장

from typing import Any, Dict, List, NamedTuple, Optional, Tuple

from crawl.company_repository import (
    EXCLUDED_COMPANY_IDS_SQL,
    MAX_ERROR_LENGTH,
    SOURCE_WANTED,
    save_source_data,
)
from crawl.database import connect
from crawl.nps_match import with_former_name, with_workplace_name

SOURCE_NPS = "NPS"
# 국민연금 값으로 계산한 추정값
SOURCE_ESTIMATE = "ESTIMATE"
SOURCE_FSC = "FSC"
SOURCE_DART = "DART"
SOURCE_VENTURE = "VENTURE"
# 회원이 국민연금에서 고른 사업장. 원티드 값이 없는 회사의 대조 기준
SOURCE_CHOSEN = "CHOSEN"

# 같은 사업장을 고른 회원이 여럿이어도 번호에 이름과 주소가 들어 있어 값이 같음
_SEED_CHOSEN_SQL = """
WITH chosen AS (
    SELECT DISTINCT ON (current_company_external_id)
           current_company_external_id AS external_id, current_company_workplace AS workplace
      FROM member_job_preference
     WHERE current_company_workplace IS NOT NULL
), added AS (
    INSERT INTO company_profile (platform, external_id, name)
    SELECT 'NPS', external_id, workplace ->> 'name' FROM chosen
    ON CONFLICT (platform, external_id) DO NOTHING
    RETURNING id, external_id
)
INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)
SELECT added.id, 'CHOSEN', 'FETCHED', chosen.workplace, timezone('Asia/Seoul', now())
  FROM added JOIN chosen USING (external_id)
"""

# 대조할 값을 주는 출처를 모은 회사만 고름. 모은 회사와 확인 못 한 회사는 하루가 지나면 오래된 것부터 다시 읽음
# (사용자 결정 2026-12-28: 원티드 밖 출처는 계속 갱신). 회차마다 안 읽은 회사가 먼저
# 회원의 지금 회사. 관리자가 제외했어도 읽고, 먼저 읽음
# 등록보다 먼저 «확인 못 함» 으로 끝난 출처는 하루를 기다리지 않음. 옛 이름을 적은 효과가 바로 나야 함
_SELECT_TARGETS_SQL = f"""
WITH current_company AS (
    SELECT COALESCE(preference.current_company_profile_id, registered.id) AS profile_id,
           max(preference.current_company_registered_at) AS registered_at,
           max(preference.current_company_former_name) AS former_name
      FROM member_job_preference preference
      LEFT JOIN company_profile registered
        ON registered.platform = CASE WHEN preference.current_company_workplace IS NULL THEN 'WANTED' ELSE 'NPS' END
       AND registered.external_id = preference.current_company_external_id
     GROUP BY 1
)
SELECT profile.id, profile.name, mine.former_name,
       (SELECT jsonb_object_agg(collected.source, collected.payload)
          FROM company_source_data collected
         WHERE collected.company_profile_id = profile.id AND collected.status = 'FETCHED'),
       COALESCE(own.status = 'NO_MATCH', FALSE)
  FROM company_profile profile
  -- 원티드와 고른 사업장을 함께 가진 회사가 두 줄이 되지 않게 DISTINCT
  JOIN (SELECT DISTINCT company_profile_id FROM company_source_data
         WHERE source = ANY(%s) AND status = 'FETCHED') basis
    ON basis.company_profile_id = profile.id
  LEFT JOIN company_source_data own
    ON own.company_profile_id = profile.id AND own.source = %s
  LEFT JOIN current_company mine ON mine.profile_id = profile.id
 WHERE (own.id IS NULL
    OR ((own.status = 'PENDING'
         OR own.fetched_at < timezone('Asia/Seoul', now()) - interval '1 day'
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
    # 앞 회차에서 확인 못 한 회사. 또 못 찾아도 «확인 실패» 장애 판정에서 뺌
    was_unmatched: bool = False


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
    # 이번 조회로 다른 회사의 것으로 드러난 값으로 모은 다른 출처
    also_withdrawn: Tuple[str, ...] = ()
    # 회원이 고른 사업장이 원티드와 안 맞음
    rejects_chosen: bool = False


def names_to_search(target: GovTarget) -> List[str]:
    """국민연금 다음 출처가 찾을 이름"""
    workplace = target.payloads.get(SOURCE_NPS, {}).get("workplace") or {}
    return with_workplace_name(target.name, workplace.get("name"))


def seed_chosen_companies(dsn: str) -> None:
    """고른 사업장의 company_profile 과 대조 기준. 이미 있으면 그대로."""
    with connect(dsn) as connection:
        connection.execute(_SEED_CHOSEN_SQL)


def fetch_gov_targets(dsn: str, source: str, basis: str, limit: int) -> List[GovTarget]:
    """아직 읽지 않은 회사 먼저, 실패한 회사는 뒤로."""
    # 원티드 값을 대조하는 출처는 고른 사업장도 읽음. 목록에서 추가한 회사는 둘 다 가짐
    bases = [basis, SOURCE_CHOSEN] if basis == SOURCE_WANTED else [basis]
    with connect(dsn) as connection:
        rows = connection.execute(
            _SELECT_TARGETS_SQL, (bases, source, limit)
        ).fetchall()
        return [
            GovTarget(
                profile_id, with_former_name(name, former_name), payloads, was_unmatched
            )
            for profile_id, name, former_name, payloads, was_unmatched in rows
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
