# src/crawl/run_repository.py
#
# 실행 기록(pipeline_run)과 장애 기록(system_incident) 저장

from typing import Any, Dict, List, NamedTuple, Optional

from psycopg.types.json import Jsonb

from crawl.database import connect
from crawl.run_report import Incident, Judgement, RunStatus

# Spring 의 WANTED_CRAWL 과 같은 값
JOB_NAME = "wanted-crawl"

_MAX_MESSAGE_LENGTH = 500

# 상세 300건도 2시간 안에 끝남. 수동과 정기 수집이 겹칠 수 있어 RUNNING 만으로는 판정 불가
_INTERRUPT_SQL = """
UPDATE pipeline_run
   SET status = 'FAILED', finished_at = timezone('Asia/Seoul', now())
 WHERE job_name = %s AND status = 'RUNNING'
   AND started_at < timezone('Asia/Seoul', now()) - interval '3 hours'
"""
_START_SQL = """
INSERT INTO pipeline_run (job_name, status, started_at, metrics)
SELECT %s, 'RUNNING', timezone('Asia/Seoul', now()),
       jsonb_build_object('last_candidate_id', COALESCE(max(id), 0)) FROM crawl_candidate
RETURNING id, (metrics ->> 'last_candidate_id')::bigint
"""
# 덜 읽은 목록은 읽을 때마다 기록이 이어지므로 최근 회차만 봐도 충분
_SELECT_HISTORY_SQL = """
SELECT metrics FROM pipeline_run
 WHERE job_name = %s AND id < %s ORDER BY id DESC LIMIT 100
"""
_CLOSE_OPEN_SQL = """
UPDATE pipeline_run
   SET status = 'FAILED', finished_at = timezone('Asia/Seoul', now())
 WHERE job_name = %s AND status = 'RUNNING'
"""
_FINISH_SQL = """
UPDATE pipeline_run
   SET status = %s, metrics = %s, finished_at = timezone('Asia/Seoul', now())
 WHERE id = %s
RETURNING job_name
"""
_RAISE_SQL = """
INSERT INTO system_incident (source, type, message, detail, first_occurred_at, last_occurred_at)
SELECT %s, item ->> 'type', item ->> 'message', item -> 'detail',
       timezone('Asia/Seoul', now()), timezone('Asia/Seoul', now())
  FROM jsonb_array_elements(%s) item
ON CONFLICT (source, type) WHERE status = 'OPEN' DO UPDATE
   SET message = EXCLUDED.message, detail = EXCLUDED.detail,
       last_occurred_at = EXCLUDED.last_occurred_at,
       occurrence_count = system_incident.occurrence_count + 1
"""
_RESOLVE_SQL = """
UPDATE system_incident
   SET status = 'RESOLVED', resolution = 'AUTO', resolved_at = timezone('Asia/Seoul', now())
 WHERE source = %s AND status = 'OPEN' AND type = ANY(%s)
"""


class StartedRun(NamedTuple):
    run_id: int
    interrupted: bool
    # 시작할 때 저장돼 있던 마지막 후보 번호
    last_candidate_id: int


def start_run(dsn: str, job_name: str = JOB_NAME) -> StartedRun:
    with connect(dsn) as connection:
        interrupted = connection.execute(_INTERRUPT_SQL, (job_name,)).rowcount > 0
        run_id, last_id = connection.execute(_START_SQL, (job_name,)).fetchone()
        return StartedRun(run_id, interrupted, last_id)


def fetch_history(dsn: str, before_run_id: int) -> List[Dict[str, Any]]:
    """이전 회차들의 metrics. 최신순."""
    with connect(dsn) as connection:
        rows = connection.execute(_SELECT_HISTORY_SQL, (JOB_NAME, before_run_id))
        return [row[0] for row in rows.fetchall()]


def unread_after(history: List[Dict[str, Any]], source_list: str) -> Optional[int]:
    """
    목록에 덜 읽은 구간이 있으면 그 구간이 시작되는 후보 번호, 없으면 None.

    결과를 못 남긴 회차는 목록을 덜 읽고 저장했을 수 있어 시작 번호부터 다시 읽는다.
    """
    starts: List[int] = []
    for metrics in history:
        if "lists" not in metrics:
            starts.append(metrics.get("last_candidate_id", 0))
            continue
        recorded = metrics["lists"].get(source_list)
        if recorded is not None:
            if "unread_after" in recorded:
                starts.append(recorded["unread_after"])
            break
    return min(starts, default=None)


def close_open_runs(
    dsn: str, job_name: str, incident: Optional[Incident] = None
) -> bool:
    """결과를 못 남기고 끝난 실행을 실패로 닫음. 멈춘 까닭이 있으면 장애로 올림. 닫은 것이 있으면 True."""
    with connect(dsn) as connection:
        closed = connection.execute(_CLOSE_OPEN_SQL, (job_name,)).rowcount
        if incident is not None:
            connection.execute(_RAISE_SQL, (job_name, Jsonb([incident._asdict()])))
        return closed > 0


def resolve_incidents(dsn: str, job_name: str, types: List[str]) -> None:
    """실행 기록을 남기지 않는 회차에서 풀린 장애를 닫음."""
    with connect(dsn) as connection:
        connection.execute(_RESOLVE_SQL, (job_name, types))


def finish_run(
    dsn: str,
    run_id: int,
    status: RunStatus,
    metrics: Dict[str, Any],
    judgement: Judgement,
) -> None:
    """실행 결과와 장애 판정을 한 트랜잭션으로 저장한다."""
    with connect(dsn) as connection:
        job_name = connection.execute(
            _FINISH_SQL, (status.value, Jsonb(metrics), run_id)
        ).fetchone()[0]
        incidents = [
            {**incident._asdict(), "message": incident.message[:_MAX_MESSAGE_LENGTH]}
            for incident in judgement.found
        ]
        connection.execute(_RAISE_SQL, (job_name, Jsonb(incidents)))
        connection.execute(_RESOLVE_SQL, (job_name, judgement.healthy))
