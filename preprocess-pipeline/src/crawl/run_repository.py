# src/crawl/run_repository.py
#
# 실행 기록(pipeline_run)과 장애 기록(system_incident) 저장

from typing import Any, Dict, List, NamedTuple, Optional

import psycopg
from psycopg.types.json import Jsonb

from crawl.run_report import Judgement, RunStatus

# Spring 의 WANTED_CRAWL 과 같은 값
JOB_NAME = "wanted-crawl"

_CONNECT_TIMEOUT_SECONDS = 10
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
_FINISH_SQL = """
UPDATE pipeline_run
   SET status = %s, metrics = %s, finished_at = timezone('Asia/Seoul', now())
 WHERE id = %s
"""
_RAISE_SQL = """
INSERT INTO system_incident (source, type, message, detail, first_occurred_at, last_occurred_at)
VALUES (%s, %s, %s, %s, timezone('Asia/Seoul', now()), timezone('Asia/Seoul', now()))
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


def start_run(dsn: str) -> StartedRun:
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        interrupted = connection.execute(_INTERRUPT_SQL, (JOB_NAME,)).rowcount > 0
        run_id, last_id = connection.execute(_START_SQL, (JOB_NAME,)).fetchone()
        return StartedRun(run_id, interrupted, last_id)


def fetch_history(dsn: str, before_run_id: int) -> List[Dict[str, Any]]:
    """이전 회차들의 metrics. 최신순."""
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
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


def finish_run(
    dsn: str,
    run_id: int,
    status: RunStatus,
    metrics: Dict[str, Any],
    judgement: Judgement,
) -> None:
    """실행 결과와 장애 판정을 한 트랜잭션으로 저장한다."""
    with psycopg.connect(dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS) as connection:
        connection.execute(_FINISH_SQL, (status.value, Jsonb(metrics), run_id))
        for incident in judgement.found:
            connection.execute(
                _RAISE_SQL,
                (
                    JOB_NAME,
                    incident.type,
                    incident.message[:_MAX_MESSAGE_LENGTH],
                    Jsonb(incident.detail),
                ),
            )
        connection.execute(_RESOLVE_SQL, (JOB_NAME, judgement.healthy))
