# tests/crawl_tests/test_run_repository_db.py
#
# 실행·장애 기록 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 두 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg

from crawl import run_repository as repo
from crawl.run_report import Incident, Judgement, RunStatus

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATION = (
    Path(__file__).resolve().parents[3]
    / "hirelog-api/src/main/resources/db/migration/V17__create_pipeline_run_and_system_incident.sql"
)
_BLOCKED = Incident("BLOCKED", "차단", {"status": 403})


class UnreadAfterTest(unittest.TestCase):
    def test_가장_최근에_읽은_기록까지만_본다(self):
        gap = {"lists": {"dev": {"unread_after": 5}}}
        done = {"lists": {"dev": {}}}
        other = {"lists": {"ax": {}}}
        crashed = {"last_candidate_id": 7}
        cases = (
            ([], None),
            ([done, gap], None),
            ([gap, done], 5),
            ([other, gap], 5),
            ([crashed, done], 7),
            ([crashed, gap], 5),
        )
        for history, expected in cases:
            with self.subTest(history=history):
                self.assertEqual(repo.unread_after(history, "dev"), expected)


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class RunRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS pipeline_run, system_incident, crawl_candidate"
            )
            connection.execute("CREATE TABLE crawl_candidate (id BIGINT)")
            connection.execute("INSERT INTO crawl_candidate VALUES (3), (8)")
            connection.execute(_MIGRATION.read_text(encoding="utf-8"))

    def query(self, sql):
        with psycopg.connect(DSN) as connection:
            return connection.execute(sql).fetchall()

    def finish(self, found=(), healthy=(), status=RunStatus.SUCCEEDED):
        run_id = repo.start_run(DSN).run_id
        repo.finish_run(
            DSN, run_id, status, {"n": 1}, Judgement(list(found), list(healthy))
        )

    def test_실행_결과를_남긴다(self):
        self.finish(status=RunStatus.BLOCKED)

        self.assertEqual(
            self.query(
                "SELECT job_name, status, metrics, finished_at IS NOT NULL FROM pipeline_run"
            ),
            [("wanted-crawl", "BLOCKED", {"n": 1}, True)],
        )

    def test_시작할_때_마지막_후보_번호를_남기고_이전_회차만_돌려준다(self):
        self.finish()
        started = repo.start_run(DSN)
        later = repo.start_run(DSN)

        self.assertEqual(started.last_candidate_id, 8)
        self.assertEqual(repo.fetch_history(DSN, started.run_id), [{"n": 1}])
        self.assertEqual(
            repo.fetch_history(DSN, later.run_id), [{"last_candidate_id": 8}, {"n": 1}]
        )

    def test_끝나지_못한_실행을_닫고_장애를_올린다(self):
        repo.start_run(DSN)
        repo.start_run(DSN, "recommend-vector")

        repo.close_open_runs(DSN, "recommend-vector", _BLOCKED)
        repo.close_open_runs(DSN, "recommend-vector", None)

        self.assertEqual(
            self.query(
                "SELECT job_name, status, finished_at IS NOT NULL FROM pipeline_run ORDER BY id"
            ),
            [
                ("wanted-crawl", "RUNNING", False),
                ("recommend-vector", "FAILED", True),
            ],
        )
        self.assertEqual(
            self.query("SELECT source, type, occurrence_count FROM system_incident"),
            [("recommend-vector", "BLOCKED", 1)],
        )

        repo.resolve_incidents(DSN, "wanted-crawl", ["BLOCKED"])
        self.assertEqual(self.query("SELECT status FROM system_incident"), [("OPEN",)])
        repo.resolve_incidents(DSN, "recommend-vector", ["BLOCKED"])
        self.assertEqual(
            self.query("SELECT status FROM system_incident"), [("RESOLVED",)]
        )

    def test_작업마다_실행과_장애를_따로_남긴다(self):
        self.finish([_BLOCKED])
        run_id = repo.start_run(DSN, "company-gov").run_id
        repo.finish_run(
            DSN,
            run_id,
            RunStatus.SUCCEEDED,
            {},
            Judgement([Incident("NPS_FAILED", "실패", {})], ["BLOCKED"]),
        )

        self.assertEqual(
            self.query("SELECT job_name FROM pipeline_run ORDER BY id"),
            [("wanted-crawl",), ("company-gov",)],
        )
        self.assertEqual(
            self.query("SELECT source, type, status FROM system_incident ORDER BY id"),
            [
                ("wanted-crawl", "BLOCKED", "OPEN"),
                ("company-gov", "NPS_FAILED", "OPEN"),
            ],
        )

    def test_같은_장애는_한_행에_횟수만_올린다(self):
        self.finish([_BLOCKED])
        self.finish([_BLOCKED])

        self.assertEqual(
            self.query(
                "SELECT source, type, status, occurrence_count FROM system_incident"
            ),
            [("wanted-crawl", "BLOCKED", "OPEN", 2)],
        )

    def test_정상으로_판정한_종류만_자동으로_해결한다(self):
        self.finish([_BLOCKED, Incident("LIST_EMPTY", "빈 목록", {})])
        self.finish(healthy=["BLOCKED"])

        self.assertEqual(
            self.query(
                "SELECT type, status, resolution FROM system_incident ORDER BY type"
            ),
            [("BLOCKED", "RESOLVED", "AUTO"), ("LIST_EMPTY", "OPEN", None)],
        )

    def test_해결된_뒤_다시_나면_새_장애로_남긴다(self):
        self.finish([_BLOCKED])
        self.finish(healthy=["BLOCKED"])
        self.finish([_BLOCKED])

        self.assertEqual(
            self.query(
                "SELECT status, occurrence_count FROM system_incident ORDER BY id"
            ),
            [("RESOLVED", 1), ("OPEN", 1)],
        )

    def test_오래_멈춘_실행만_끊긴_것으로_본다(self):
        self.assertFalse(repo.start_run(DSN).interrupted)
        # 수동 수집과 정기 수집은 겹쳐 돌 수 있음
        self.assertFalse(repo.start_run(DSN).interrupted)
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "UPDATE pipeline_run SET started_at = started_at - interval '4 hours'"
            )

        self.assertTrue(repo.start_run(DSN).interrupted)
        self.assertEqual(
            self.query(
                "SELECT status, count(*) FROM pipeline_run GROUP BY status ORDER BY status"
            ),
            [("FAILED", 2), ("RUNNING", 1)],
        )


if __name__ == "__main__":
    unittest.main()
