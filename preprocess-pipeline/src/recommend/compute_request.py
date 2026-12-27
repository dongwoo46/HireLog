# src/recommend/compute_request.py
#
# 회원이 누른 «지금 계산»(recommend_request) 집기와 끝냄. 요청은 Spring 이 남김
# 기다리는 스케줄러가 부르므로 numpy 를 쓰는 모듈을 부르지 않음

from crawl.database import connect
from recommend import score_job, vector_job

# 스케줄러가 하나라, 확인하는 순간 RUNNING 인 것은 꺼지거나 기록에 실패해 끝내지 못한 요청
_CLAIM_SQL = """
UPDATE recommend_request SET status = 'RUNNING', started_at = timezone('Asia/Seoul', now())
 WHERE status IN ('WAITING', 'RUNNING')
"""
# 메모리가 모자라 계산하지 않은 회차도 종료코드가 0 이라 실행 기록으로 판정
# 읽을 새 공고가 없는 벡터 회차는 기록이 없고, 점수는 반드시 있어야 함
_FINISH_SQL = """
UPDATE recommend_request request
   SET finished_at = timezone('Asia/Seoul', now()),
       status = CASE WHEN (
           SELECT bool_and(last.status = 'SUCCEEDED') AND bool_or(last.job_name = %(score)s)
             FROM (SELECT DISTINCT ON (job_name) job_name, status FROM pipeline_run
                    WHERE job_name IN (%(vector)s, %(score)s) AND started_at >= request.started_at
                    ORDER BY job_name, id DESC) last
       ) THEN 'SUCCEEDED' ELSE 'FAILED' END
 WHERE request.status = 'RUNNING'
"""


def claim_requests(dsn: str) -> bool:
    """밀린 요청을 모두 계산 중으로 바꿈. 하나도 없으면 False."""
    with connect(dsn) as connection:
        return connection.execute(_CLAIM_SQL).rowcount > 0


def finish_requests(dsn: str) -> None:
    """집은 요청을 그 뒤의 실행 결과로 끝냄."""
    with connect(dsn) as connection:
        connection.execute(
            _FINISH_SQL, {"vector": vector_job.JOB_NAME, "score": score_job.JOB_NAME}
        )
