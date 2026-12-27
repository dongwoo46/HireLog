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
# 점수 회차는 한 회원만 실패해도 FAILED 라, 실패한 회원이 적혀 있으면 이 회원이 그 안에 있는지로 가름
_FINISH_SQL = """
UPDATE recommend_request request
   SET finished_at = timezone('Asia/Seoul', now()),
       status = CASE WHEN (
           SELECT %(completed)s AND bool_or(last.job_name = %(score)s) AND bool_and(
                      last.status = 'SUCCEEDED' OR (last.job_name = %(score)s
                      AND last.metrics ->> 'error_type' IS NULL
                      AND COALESCE(last.metrics -> 'failed', '{}') <> '{}'
                      AND NOT jsonb_exists(last.metrics -> 'failed', request.member_id::text)))
             FROM (SELECT DISTINCT ON (job_name) job_name, status, metrics FROM pipeline_run
                    WHERE job_name IN (%(vector)s, %(score)s) AND started_at >= request.started_at
                    ORDER BY job_name, id DESC) last
       ) THEN 'SUCCEEDED' ELSE 'FAILED' END
 WHERE request.status = 'RUNNING'
"""


def claim_requests(dsn: str) -> bool:
    """밀린 요청을 모두 계산 중으로 바꿈. 하나도 없으면 False."""
    with connect(dsn) as connection:
        return connection.execute(_CLAIM_SQL).rowcount > 0


def finish_requests(dsn: str, completed: bool) -> None:
    """
    집은 요청을 그 뒤의 실행 결과로 끝냄

    completed 는 계산 프로세스가 모두 스스로 끝났는지. 기록을 남기기 전에 죽으면 실행 기록만으로는 모름
    """
    with connect(dsn) as connection:
        connection.execute(
            _FINISH_SQL,
            {
                "vector": vector_job.JOB_NAME,
                "score": score_job.JOB_NAME,
                "completed": completed,
            },
        )
