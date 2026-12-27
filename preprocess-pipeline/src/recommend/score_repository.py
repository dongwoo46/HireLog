# src/recommend/score_repository.py
#
# 추천 점수의 재료 읽기와 점수(recommend_prediction), 연봉 모델(recommend_model) 저장

import base64
import logging
from datetime import datetime, timedelta
from itertools import groupby
from typing import Any, Dict, Iterable, List, Mapping, NamedTuple, Optional, Tuple

import numpy as np
from psycopg.rows import dict_row
from psycopg.types.json import Jsonb

from crawl.database import connect
from recommend.embedding_model import DIMENSION
from recommend.profile_file import TopicClassifier
from recommend.salary_model import SalaryModel, Trained
from recommend.score_input import Member, Posting, clean_company, make_posting
from recommend.start_score import SCORER, PostingScore
from recommend.taste_repository import TasteUpdate, find_taste_time, save_taste
from recommend.vector_repository import SECTION_RESPONSIBILITY

logger = logging.getLogger(__name__)

# 이보다 덜 바뀐 점수는 새 행을 남기지 않음
_MIN_CHANGE = 0.05
# 다시 학습할 때마다 조금씩 움직이는 예상 연봉의 범위. 이만큼(비율) 달라져야 바뀐 것으로 봄
_MIN_SALARY_CHANGE = 0.05
_SALARY_RANGE = ("low", "high")
_SALARY = "SALARY"
# 모르는 정도가 이만큼(별 개수) 달라져야 바뀐 것으로 봄
_MIN_UNCERTAINTY_CHANGE = 0.2
# 사용자 결정(26-12-27)
_KEEP_DAYS = 30
_FLOAT = "<f2"

_MEMBERS_SQL = """
SELECT profile.member_id FROM member_career_profile profile
  JOIN member ON member.id = profile.member_id
 WHERE member.status = 'ACTIVE' AND profile.model = %s ORDER BY profile.member_id
"""
_MEMBER_SQL = """
SELECT interest_work_vectors, interest_requirement_vectors,
       topics, topic_classifier, interest_skills,
       ARRAY(SELECT company_profile_id FROM member_company_interest
              WHERE member_id = profile.member_id AND level IN ('TOP', 'INTERESTED')) AS companies
  FROM member_career_profile profile WHERE member_id = %s
"""
# 글이 바뀐 뒤 벡터를 아직 다시 계산하지 않은 공고도 옛 벡터로 매김. 벡터가 없는 공고만 빠짐
_POSTINGS_SQL = """
SELECT posting.id, posting.brand_position_name, posting.position_category_name,
       posting.responsibilities, posting.required_qualifications,
       posting.preferred_qualifications, posting.benefits, posting.additional_info,
       posting.summary_text, posting.tech_stack, posting.min_years, posting.is_remote,
       feature.features
  FROM job_summary posting
  LEFT JOIN recommend_feature feature
    ON feature.job_summary_id = posting.id AND feature.member_id = %s
 WHERE posting.is_active ORDER BY posting.id
"""
_VECTORS_SQL = """
SELECT line.job_summary_id, line.section, line.embedding FROM job_text_vector line
  JOIN job_summary posting ON posting.id = line.job_summary_id AND posting.is_active
 WHERE line.model = %s ORDER BY line.job_summary_id, line.section, line.line_no
"""
_COMPANIES_SQL = """
SELECT DISTINCT ON (features #>> '{company,companyId}') features -> 'company'
  FROM recommend_feature
 WHERE features #>> '{company,companyId}' IS NOT NULL
 ORDER BY features #>> '{company,companyId}', computed_at DESC
"""
_LATEST_SQL = """
SELECT DISTINCT ON (job_summary_id) job_summary_id, scorer, scores, evidence, readiness, uncertainty
  FROM recommend_prediction WHERE member_id = %s
 ORDER BY job_summary_id, computed_at DESC
"""
# 배포 중 두 회차가 겹쳐도 늦게 저장한 쪽의 시각이 늦게 함. 목록은 마지막 시각까지의 점수로 이어 읽음
_LOCK_SQL = """
SELECT timezone('Asia/Seoul', clock_timestamp())
  FROM (SELECT pg_advisory_xact_lock(hashtextextended('recommend_prediction:' || %s, 0)) OFFSET 0) locked
"""
_MODEL_LOCK_SQL = (
    "SELECT pg_advisory_xact_lock(hashtextextended('recommend_model:' || %s, 0))"
)
_INSERT_SQL = """
INSERT INTO recommend_prediction
       (member_id, job_summary_id, scorer, scores, evidence, readiness, uncertainty, computed_at)
SELECT %s, (item ->> 'id')::bigint, %s, item -> 'scores', item -> 'evidence',
       item -> 'readiness', (item ->> 'uncertainty')::real, %s::timestamp
  FROM jsonb_array_elements(%s) item
"""

# 30일 전의 순위도 다시 만들 수 있게, 그때 이미 새 점수로 바뀌어 있던 행만 지움
_DELETE_OLD_SQL = """
DELETE FROM recommend_prediction old
 WHERE old.member_id = %(member)s AND old.computed_at < %(until)s
   AND EXISTS (SELECT 1 FROM recommend_prediction newer
                WHERE newer.member_id = old.member_id AND newer.job_summary_id = old.job_summary_id
                  AND newer.computed_at > old.computed_at AND newer.computed_at <= %(until)s)
"""


class Prediction(NamedTuple):
    score: PostingScore
    readiness: Dict[str, Any]


class PostingVectors(NamedTuple):
    work: np.ndarray
    requirement: np.ndarray


def fetch_members(dsn: str, model_key: str) -> List[int]:
    """계산할 회원. 커리어 파일을 올린 회원만."""
    with connect(dsn) as connection:
        return [row[0] for row in connection.execute(_MEMBERS_SQL, (model_key,))]


def fetch_member(dsn: str, member_id: int) -> Member:
    with connect(dsn) as connection:
        cursor = connection.cursor(row_factory=dict_row)
        row = cursor.execute(_MEMBER_SQL, (member_id,)).fetchone()
    if row is None:
        # 계산하는 사이 파일이 지워짐
        raise LookupError("career profile is gone")
    return to_member(row)


def to_member(row: Mapping[str, Any]) -> Member:
    skills = row["interest_skills"]
    most = max((item["postings"] for item in skills), default=1)
    return Member(
        interest_work=_vectors(row["interest_work_vectors"]),
        interest_requirement=_vectors(row["interest_requirement_vectors"]),
        growth_need={
            item["topic"]: item["demand"] * item["gap"] for item in row["topics"]
        },
        topic_gap={item["topic"]: item["gap"] for item in row["topics"]},
        classifier=TopicClassifier(
            **{
                name: _floats(base64.b64decode(encoded))
                for name, encoded in row["topic_classifier"].items()
            }
        ),
        interest_skills={item["skill"]: item["postings"] / most for item in skills},
        interested_companies=set(row["companies"]),
    )


def fetch_vectors(dsn: str, model_key: str) -> Dict[int, PostingVectors]:
    """공고마다 줄별 벡터. 모든 회원이 함께 씀."""
    vectors: Dict[int, PostingVectors] = {}
    with connect(dsn) as connection, connection.cursor("job_vectors") as cursor:
        rows = cursor.execute(_VECTORS_SQL, (model_key,))
        # 공고 하나씩 배열로 바꿔 모든 줄을 두 벌 들고 있지 않게 함
        for posting_id, lines in groupby(rows, key=lambda row: row[0]):
            found = _posting_vectors(lines)
            if found is None:
                continue
            if all(np.isfinite(part).all() for part in found):
                vectors[posting_id] = found
            else:
                # 하나라도 섞이면 순위의 기준이 깨져 모든 공고의 점수가 사라짐
                logger.warning(
                    "[RECOMMEND_VECTOR_BROKEN]", extra={"job_summary_id": posting_id}
                )
    return vectors


def _posting_vectors(lines: Iterable[Tuple[Any, ...]]) -> Optional[PostingVectors]:
    """업무나 자격 줄이 없으면 None."""
    sections: Dict[bool, List[np.ndarray]] = {True: [], False: []}
    for _, section, embedding in lines:
        sections[section == SECTION_RESPONSIBILITY].append(
            np.asarray(embedding, dtype=np.float32)
        )
    if not sections[True] or not sections[False]:
        return None
    return PostingVectors(np.array(sections[True]), np.array(sections[False]))


def fetch_postings(
    dsn: str, member_id: int, vectors: Mapping[int, PostingVectors]
) -> List[Posting]:
    """벡터가 있는 활성 공고. 마감된 공고도 순위의 폭을 안정되게 하려고 함께 매김."""
    with connect(dsn) as connection:
        cursor = connection.cursor(row_factory=dict_row)
        rows = cursor.execute(_POSTINGS_SQL, (member_id,)).fetchall()
    return [
        make_posting(row, *vectors[row["id"]]) for row in rows if row["id"] in vectors
    ]


def save_predictions(
    dsn: str,
    member_id: int,
    predictions: Iterable[Prediction],
    taste: Optional[TasteUpdate] = None,
) -> int:
    """크게 바뀐 공고만 새 행으로 남김. 한 트랜잭션이라 목록이 반쯤 바뀐 순위를 읽지 않음."""
    with connect(dsn) as connection:
        cursor = connection.cursor(row_factory=dict_row)
        now = connection.execute(_LOCK_SQL, (member_id,)).fetchone()[0]
        if taste and find_taste_time(connection, member_id) != taste.seen_at:
            # 배포 중 겹친 다른 회차가 더 새 자료로 먼저 남김
            logger.info("[RECOMMEND_SCORE_OUTDATED]", extra={"member_id": member_id})
            return 0
        rows = cursor.execute(_LATEST_SQL, (member_id,)).fetchall()
        saved = {row["job_summary_id"]: row for row in rows}
        changed = [
            {
                "id": item.score.job_summary_id,
                "scores": item.score.scores,
                "evidence": item.score.evidence,
                "uncertainty": item.score.uncertainty,
                "readiness": item.readiness,
            }
            for item in predictions
            if _has_changed(saved.get(item.score.job_summary_id), item)
        ]
        if changed:
            connection.execute(_INSERT_SQL, (member_id, SCORER, now, Jsonb(changed)))
        if taste and taste.new:
            save_taste(connection, member_id, taste.new, now)
        connection.execute(
            _DELETE_OLD_SQL,
            {"member": member_id, "until": now - timedelta(days=_KEEP_DAYS)},
        )
    return len(changed)


def _has_changed(saved: Optional[Mapping[str, Any]], new: Prediction) -> bool:
    if saved is None or saved["scorer"] != SCORER:
        return True
    if saved["readiness"] != new.readiness:
        return True
    score = new.score
    if not _is_same_evidence(saved["evidence"], score.evidence):
        return True
    if not _is_same_uncertainty(saved["uncertainty"], score.uncertainty):
        return True
    before = saved["scores"]
    return before.keys() != score.scores.keys() or any(
        abs(before[name] - value) >= _MIN_CHANGE for name, value in score.scores.items()
    )


def _is_same_uncertainty(before: Optional[float], after: Optional[float]) -> bool:
    if before is None or after is None:
        return before is after
    return abs(before - after) < _MIN_UNCERTAINTY_CHANGE


def _is_same_evidence(before: Mapping[str, Any], after: Mapping[str, Any]) -> bool:
    old, new = before.get("PAY") or {}, after.get("PAY") or {}
    if all(key in side for key in _SALARY_RANGE for side in (old, new)):
        if any(
            abs(new[key] - old[key]) >= old[key] * _MIN_SALARY_CHANGE
            for key in _SALARY_RANGE
        ):
            return False
        kept = {key: old[key] for key in _SALARY_RANGE}
        after = {**after, "PAY": {**new, **kept}}
    return before == after


# --- 연봉 모델


def fetch_companies(dsn: str) -> List[Dict[str, Any]]:
    """회사마다 한 번. 회사 값은 회원과 상관없이 같음."""
    with connect(dsn) as connection:
        return [clean_company(row[0]) for row in connection.execute(_COMPANIES_SQL)]


def is_salary_trained_since(dsn: str, since: datetime) -> bool:
    with connect(dsn) as connection:
        row = connection.execute(
            "SELECT EXISTS (SELECT 1 FROM recommend_model WHERE kind = %s AND created_at >= %s)",
            (_SALARY, since),
        ).fetchone()
        return bool(row and row[0])


def fetch_salary_model(dsn: str) -> Optional[SalaryModel]:
    with connect(dsn) as connection:
        row = connection.execute(
            "SELECT parameters FROM recommend_model WHERE kind = %s AND status = 'ACTIVE'",
            (_SALARY,),
        ).fetchone()
    return SalaryModel(**row[0]) if row else None


def save_salary_model(dsn: str, trained: Trained) -> None:
    """비교 기준보다 나을 때만 사용 중으로 바꿈. 나쁘면 쓰던 모델도 내림."""
    status = "ACTIVE" if trained.validation.is_better else "CANDIDATE"
    with connect(dsn) as connection:
        # 배포 중 두 회차가 함께 학습하면 사용 중인 모델이 둘이 되려다 한쪽이 실패함
        connection.execute(_MODEL_LOCK_SQL, (_SALARY,))
        connection.execute(
            "UPDATE recommend_model SET status = 'RETIRED' WHERE kind = %s AND status = 'ACTIVE'",
            (_SALARY,),
        )
        connection.execute(
            "INSERT INTO recommend_model (kind, status, parameters, validation, sample_count, created_at)"
            " VALUES (%s, %s, %s, %s, %s, timezone('Asia/Seoul', now()))",
            (
                _SALARY,
                status,
                Jsonb(trained.model._asdict()),
                Jsonb(trained.validation._asdict()),
                trained.validation.companies,
            ),
        )


def _vectors(raw: bytes) -> np.ndarray:
    return _floats(raw).reshape(-1, DIMENSION)


def _floats(raw: bytes) -> np.ndarray:
    return np.frombuffer(raw, dtype=_FLOAT).astype(np.float32)
