# src/recommend/vector_repository.py
#
# 공고의 줄별 벡터(job_text_vector) 저장

from typing import Collection, List, NamedTuple

from crawl.database import connect

SECTION_RESPONSIBILITY = "RESPONSIBILITY"
SECTION_REQUIREMENT = "REQUIREMENT"

# 제목은 쓸 줄이 없는 공고의 비교 문장이라 함께 넣음
_TEXT_HASH = (
    "md5(concat_ws(chr(31), posting.brand_position_name,"
    " posting.responsibilities, posting.required_qualifications))"
)
_FETCH_SQL = f"""
SELECT posting.id, posting.brand_position_name, posting.responsibilities,
       posting.required_qualifications, {_TEXT_HASH}
  FROM job_summary posting
 WHERE posting.is_active AND posting.id <> ALL(%s::bigint[])
   AND NOT EXISTS (SELECT 1 FROM job_text_vector line
                    WHERE line.job_summary_id = posting.id AND line.model = %s
                      AND line.text_hash = {_TEXT_HASH})
 ORDER BY posting.id DESC LIMIT %s
"""
_DELETE_SQL = "DELETE FROM job_text_vector WHERE job_summary_id = %s AND model = %s"
_INSERT_SQL = """
INSERT INTO job_text_vector
       (job_summary_id, model, section, line_no, embedding, text_hash, created_at)
VALUES (%s, %s, %s, %s, %s::real[], %s, timezone('Asia/Seoul', now()))
"""


class VectorTarget(NamedTuple):
    job_summary_id: int
    title: str
    responsibilities: str
    requirements: str
    text_hash: str


class LineVector(NamedTuple):
    section: str
    line_no: int
    embedding: List[float]


def fetch_vector_targets(
    dsn: str, model: str, limit: int, skip: Collection[int] = ()
) -> List[VectorTarget]:
    """벡터가 없거나 글이 바뀐 공고. 새 공고부터. skip 은 이번 회차에 이미 다룬 공고."""
    with connect(dsn) as connection:
        rows = connection.execute(_FETCH_SQL, (list(skip), model, limit)).fetchall()
    return [VectorTarget(*row) for row in rows]


def save_vectors(
    dsn: str, model: str, target: VectorTarget, lines: List[LineVector]
) -> None:
    """공고 하나의 줄을 한 트랜잭션으로 모두 바꿈."""
    rows = [(target.job_summary_id, model, *line, target.text_hash) for line in lines]
    with connect(dsn) as connection, connection.cursor() as cursor:
        cursor.execute(_DELETE_SQL, (target.job_summary_id, model))
        cursor.executemany(_INSERT_SQL, rows)
