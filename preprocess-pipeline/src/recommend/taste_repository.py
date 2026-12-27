# src/recommend/taste_repository.py
#
# 회원의 평점과 행동 읽기, 배운 취향(recommend_model 의 TASTE) 읽고 쓰기
# 기다리는 스케줄러도 읽으므로 numpy 를 쓰는 모듈을 부르지 않음

from datetime import datetime
from enum import Enum
from typing import Any, Dict, NamedTuple, Optional

import psycopg
from psycopg import IsolationLevel
from psycopg.types.json import Jsonb

from crawl.database import connect
from recommend.categories import DEFAULT_WEIGHTS
from recommend.taste_signal import CompanyLevel, PostingAction, Rating, Signals

_TASTE = "TASTE"


class TasteStatus(str, Enum):
    """V42 의 ck_recommend_model_status 와 같은 값"""

    ACTIVE = "ACTIVE"
    # 시작 점수보다 나빠 쓰지 않음
    CANDIDATE = "CANDIDATE"
    RETIRED = "RETIRED"


_RATINGS_SQL = """
SELECT job_summary_id, fit_rating, COALESCE(aspect_ratings, '{}'), COALESCE(fit_reasons, '{}'),
       apply_intent, rating_source, rated_at
  FROM member_job_summary WHERE member_id = %s AND fit_rating IS NOT NULL
"""
_APPLIED_SQL = """
SELECT job_summary_id, updated_at FROM member_job_summary WHERE member_id = %s AND save_type = 'APPLY'
"""
_OPENED_SQL = """
SELECT job_summary_id, max(occurred_at) FROM member_job_event
 WHERE member_id = %s AND kind = 'SOURCE_OPENED' GROUP BY job_summary_id
"""
_LEVELS_SQL = """
SELECT company_profile_id, level, updated_at FROM member_company_interest WHERE member_id = %s
"""
_WEIGHTS_SQL = "SELECT weights FROM member_recommend_weight WHERE member_id = %s"
# 매기거나 지우거나 고친 것이 하나라도 있으면 달라짐
_MARK = """
md5(concat_ws('|',
  (SELECT concat(count(*), ',', max(rated_at)) FROM member_job_summary
    WHERE member_id = profile.member_id AND fit_rating IS NOT NULL),
  (SELECT concat(count(*), ',', max(updated_at)) FROM member_job_summary
    WHERE member_id = profile.member_id AND save_type = 'APPLY'),
  (SELECT count(DISTINCT job_summary_id) FROM member_job_event
    WHERE member_id = profile.member_id AND kind = 'SOURCE_OPENED'),
  (SELECT concat(count(*), ',', max(updated_at)) FROM member_company_interest WHERE member_id = profile.member_id),
  (SELECT updated_at FROM member_recommend_weight WHERE member_id = profile.member_id)))
"""
_FIND_MARK_SQL = (
    f"SELECT {_MARK} FROM member_career_profile profile WHERE member_id = %s"
)
_LATEST_SQL = """
SELECT parameters ->> 'signals', status, validation, sample_count, created_at FROM recommend_model
 WHERE kind = 'TASTE' AND member_id = %s ORDER BY created_at DESC, id DESC LIMIT 1
"""
# 배운 적이 없으면 배울 것이 생겼을 때만. 비중만 바꾼 회원은 다시 계산하지 않아도 바로 반영됨
_HAS_NEW_SQL = f"""
SELECT EXISTS (
  SELECT 1 FROM member_career_profile profile
    JOIN member ON member.id = profile.member_id AND member.status = 'ACTIVE'
    LEFT JOIN LATERAL (SELECT parameters ->> 'signals' AS mark FROM recommend_model
                        WHERE kind = 'TASTE' AND member_id = profile.member_id
                        ORDER BY created_at DESC, id DESC LIMIT 1) latest ON TRUE
   WHERE profile.model = %s AND CASE WHEN latest.mark IS NOT NULL THEN latest.mark <> {_MARK}
              ELSE EXISTS (SELECT 1 FROM member_job_summary
                            WHERE member_id = profile.member_id AND (fit_rating IS NOT NULL OR save_type = 'APPLY'))
                OR EXISTS (SELECT 1 FROM member_job_event
                            WHERE member_id = profile.member_id AND kind = 'SOURCE_OPENED')
                OR EXISTS (SELECT 1 FROM member_company_interest WHERE member_id = profile.member_id) END)
"""


class SavedTaste(NamedTuple):
    """앞 회차가 남긴 것"""

    mark: str
    is_used: bool
    # 마지막 검증 결과. 검증한 적이 없으면 빈 값
    validation: Dict[str, Any]
    ratings: int
    created_at: datetime


class TasteSource(NamedTuple):
    signals: Signals
    weights: Dict[str, float]
    # 이 자료로 배웠다는 표시. 달라지면 다시 배움
    mark: str
    saved: Optional[SavedTaste]


class NewTaste(NamedTuple):
    """이번에 남길 것"""

    parameters: Dict[str, Any]
    validation: Dict[str, Any]
    ratings: int
    # 시작 점수보다 나빠 쓰지 않으면 False
    is_used: bool


class TasteUpdate(NamedTuple):
    # 앞 회차와 같은 자료로 배웠으면 None
    new: Optional[NewTaste]
    # 계산할 때 본 마지막 취향의 시각. 그 뒤 다른 회차가 남겼으면 이번 것은 옛 자료임
    seen_at: Optional[datetime]


def has_new_signals(dsn: str, model_key: str) -> bool:
    """마지막으로 배운 뒤 평점, 지원, 회사 단계, 비중이 바뀐 회원이 있는지."""
    with connect(dsn) as connection:
        row = connection.execute(_HAS_NEW_SQL, (model_key,)).fetchone()
        return bool(row and row[0])


def fetch_taste_source(dsn: str, member_id: int) -> TasteSource:
    with connect(dsn) as connection:
        # 읽는 사이 매긴 평점이 표시에만 들어가면 그 평점을 영영 배우지 않음
        connection.isolation_level = IsolationLevel.REPEATABLE_READ

        def read(sql: str):
            return connection.execute(sql, (member_id,)).fetchall()

        mark = read(_FIND_MARK_SQL)
        if not mark:
            # 계산하는 사이 파일이 지워짐
            raise LookupError("career profile is gone")
        weights = read(_WEIGHTS_SQL)
        latest = read(_LATEST_SQL)
        return TasteSource(
            signals=Signals(
                ratings=[Rating(*row) for row in read(_RATINGS_SQL)],
                applied=[PostingAction(*row) for row in read(_APPLIED_SQL)],
                opened=[PostingAction(*row) for row in read(_OPENED_SQL)],
                levels=[CompanyLevel(*row) for row in read(_LEVELS_SQL)],
            ),
            weights=weights[0][0] if weights else dict(DEFAULT_WEIGHTS),
            mark=mark[0][0],
            saved=_to_saved(*latest[0]) if latest else None,
        )


def _to_saved(
    mark: str,
    status: str,
    validation: Dict[str, Any],
    ratings: int,
    created_at: datetime,
) -> SavedTaste:
    is_used = TasteStatus(status) is not TasteStatus.CANDIDATE
    return SavedTaste(mark, is_used, validation, ratings, created_at)


def find_taste_time(
    connection: psycopg.Connection, member_id: int
) -> Optional[datetime]:
    row = connection.execute(
        "SELECT max(created_at) FROM recommend_model WHERE kind = %s AND member_id = %s",
        (_TASTE, member_id),
    ).fetchone()
    return row[0] if row else None


def save_taste(
    connection: psycopg.Connection, member_id: int, taste: NewTaste, now: datetime
) -> None:
    """점수와 한 트랜잭션, 같은 시각. 목록이 그 시각까지의 점수와 비중을 함께 읽음."""
    connection.execute(
        "UPDATE recommend_model SET status = %s"
        " WHERE kind = %s AND member_id = %s AND status = %s",
        (TasteStatus.RETIRED.value, _TASTE, member_id, TasteStatus.ACTIVE.value),
    )
    status = TasteStatus.ACTIVE if taste.is_used else TasteStatus.CANDIDATE
    connection.execute(
        "INSERT INTO recommend_model (kind, member_id, status, parameters, validation, sample_count, created_at)"
        " VALUES (%s, %s, %s, %s, %s, %s, %s)",
        (
            _TASTE,
            member_id,
            status.value,
            Jsonb(taste.parameters),
            Jsonb(taste.validation),
            taste.ratings,
            now,
        ),
    )
