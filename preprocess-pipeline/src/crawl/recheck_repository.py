# src/crawl/recheck_repository.py
#
# 저장한 공고를 다시 읽은 결과의 저장. 공고(job_summary) 반영은 API 가 apply_requested_at 을 보고 함

from typing import Any, Dict, List, NamedTuple, Optional, Tuple

from psycopg.types.json import Jsonb

from crawl.company_repository import EXCLUDED_COMPANY_IDS_SQL
from crawl.database import connect

RECHECK_DAYS = 7
# 이 횟수만큼 이어서 실패한 공고는 12시간마다 다시 읽음
SLOW_AFTER_FAILURES = 3
SLOW_RETRY_HOURS = 12
# 다른 공고가 읽힌 회차에 404·410 을 이만큼 확인하면 마감
MAX_GONE_CHECKS = 3

_NOW = "timezone('Asia/Seoul', now())"

# 마감일이 지난 공고도 포함. 원티드가 마감일을 늘릴 수 있음(사용자 결정 2026-12-27)
# 방금 시도한 공고는 맨 뒤. 앞자리를 늘 실패하는 공고가 차지하면 나머지를 못 읽음
_SELECT_TARGETS_SQL = f"""
SELECT p.id, p.source_url, p.raw_hash, c.detail
  FROM job_snapshot p
  JOIN job_summary s ON s.job_snapshot_id = p.id
  JOIN crawl_candidate c ON c.url = p.source_url
 WHERE p.platform = 'WANTED' AND p.source_closed_at IS NULL AND c.detail IS NOT NULL
   AND s.is_active AND s.posting_status = 'OPEN'
   AND COALESCE(p.last_checked_at, p.created_at) < {_NOW} - make_interval(days => %s)
   AND (p.check_failed_count < %s OR p.check_attempted_at < {_NOW} - make_interval(hours => %s))
   AND NOT EXISTS (
       SELECT 1 FROM company_profile company
        WHERE company.platform = c.platform
          AND company.external_id = c.detail #>> '{{payload,company,company_id}}'
          AND company.id IN ({EXCLUDED_COMPANY_IDS_SQL}))
 ORDER BY COALESCE(p.check_attempted_at, p.last_checked_at, p.created_at), p.id
 LIMIT %s
"""
_CHECKED_SQL = f"""
UPDATE job_snapshot
   SET last_checked_at = {_NOW}, check_attempted_at = {_NOW},
       check_failed_count = 0, check_gone_count = 0, raw_hash = %(raw_hash)s,
       source_closed_at = CASE WHEN %(closed)s THEN {_NOW} ELSE source_closed_at END,
       apply_requested_at =
           CASE WHEN %(changed)s OR %(closed)s THEN {_NOW} ELSE apply_requested_at END
 WHERE id = %(snapshot_id)s
"""
# 이전 원본 보관과 새 원본 저장을 한 문장으로. 나뉘면 이전 원본을 잃을 수 있음
_ARCHIVE_SQL = f"""
UPDATE job_snapshot p
   SET raw_history = p.raw_history || jsonb_build_array(
           jsonb_build_object('replaced_at', {_NOW}, 'detail', c.detail)),
       content_changed_at = {_NOW}
  FROM crawl_candidate c
 WHERE p.id = %s AND c.url = p.source_url
"""
_REPLACE_DETAIL_SQL = """
UPDATE crawl_candidate
   SET detail = %s, detail_fetched_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
 WHERE url = %s
"""
_FAILURE_SQL = f"""
UPDATE job_snapshot
   SET check_attempted_at = {_NOW}, check_failed_count = check_failed_count + 1
 WHERE id = %s
"""
_GONE_SQL = f"""
UPDATE job_snapshot
   SET check_attempted_at = {_NOW}, check_gone_count = check_gone_count + 1,
       source_closed_at = CASE WHEN check_gone_count + 1 >= %(limit)s THEN {_NOW} END,
       apply_requested_at =
           CASE WHEN check_gone_count + 1 >= %(limit)s THEN {_NOW} ELSE apply_requested_at END
 WHERE id = ANY(%(ids)s)
"""


class RecheckTarget(NamedTuple):
    snapshot_id: int
    url: str
    # 처음 확인하는 공고는 None. 저장해 둔 원본과 비교
    raw_hash: Optional[str]
    detail: Dict[str, Any]


class Checked(NamedTuple):
    raw_hash: str
    record: Dict[str, Any]
    changed: bool
    closed: bool


def fetch_recheck_targets(dsn: str, limit: int) -> List[RecheckTarget]:
    params = (RECHECK_DAYS, SLOW_AFTER_FAILURES, SLOW_RETRY_HOURS, limit)
    with connect(dsn) as connection:
        rows = connection.execute(_SELECT_TARGETS_SQL, params).fetchall()
        return [RecheckTarget(*row) for row in rows]


def save_checked(dsn: str, target: RecheckTarget, checked: Checked) -> None:
    """확인 결과를 한 트랜잭션으로 저장. 내용이 바뀌었으면 이전 원본을 보관한 뒤 새 원본으로 바꾼다."""
    params = {
        "snapshot_id": target.snapshot_id,
        "raw_hash": checked.raw_hash,
        "changed": checked.changed,
        "closed": checked.closed,
    }
    with connect(dsn) as connection:
        if checked.changed:
            connection.execute(_ARCHIVE_SQL, (target.snapshot_id,))
            connection.execute(_REPLACE_DETAIL_SQL, (Jsonb(checked.record), target.url))
        connection.execute(_CHECKED_SQL, params)


def record_check_failure(dsn: str, snapshot_id: int) -> None:
    _execute(dsn, _FAILURE_SQL, (snapshot_id,))


def record_gone(dsn: str, snapshot_ids: List[int]) -> None:
    _execute(dsn, _GONE_SQL, {"ids": snapshot_ids, "limit": MAX_GONE_CHECKS})


def _execute(dsn: str, sql: str, params: Tuple[Any, ...] | Dict[str, Any]) -> None:
    with connect(dsn) as connection:
        connection.execute(sql, params)
