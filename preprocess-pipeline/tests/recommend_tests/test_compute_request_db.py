# tests/recommend_tests/test_compute_request_db.py
#
# «지금 계산» 요청 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀

import unittest

from recommend_tests.score_db import ACTIVE, DSN, SUSPENDED, ScoreDbCase

from crawl.run_report import Judgement, RunStatus
from crawl.run_repository import close_open_runs, finish_run, start_run
from recommend import score_job, vector_job
from recommend.compute_request import claim_requests, finish_requests


class ComputeRequestDbTest(ScoreDbCase):
    def request(self, member=ACTIVE, status="WAITING"):
        self.query(
            "INSERT INTO recommend_request (member_id, status, requested_at, finished_at)"
            " VALUES (%s, %s, now(), CASE WHEN %s IN ('SUCCEEDED', 'FAILED') THEN now() END) RETURNING 1",
            member,
            status,
            status,
        )

    def run_job(self, job_name, status, **metrics):
        run = start_run(DSN, job_name)
        finish_run(DSN, run.run_id, status, metrics, Judgement([], []))

    def statuses(self):
        return dict(self.query("SELECT member_id, status FROM recommend_request"))

    def test_요청이_없으면_아무것도_집지_않는다(self):
        self.request(status="SUCCEEDED")

        self.assertFalse(claim_requests(DSN))
        self.assertEqual(self.statuses(), {ACTIVE: "SUCCEEDED"})

    def test_기다리는_요청과_앞에서_끝내지_못한_요청을_함께_집는다(self):
        self.request()
        self.request(SUSPENDED, status="RUNNING")

        self.assertTrue(claim_requests(DSN))
        self.assertEqual(self.statuses(), {ACTIVE: "RUNNING", SUSPENDED: "RUNNING"})
        started = self.query("SELECT count(started_at) FROM recommend_request")
        self.assertEqual(started, [(2,)])

    def test_마지막_실행의_결과로_성공과_실패를_가른다(self):
        succeeded, failed = RunStatus.SUCCEEDED, RunStatus.FAILED
        vector, score = vector_job.JOB_NAME, score_job.JOB_NAME
        cases = (
            # 읽을 새 공고가 없으면 벡터 실행은 기록되지 않음
            ("점수만 성공", [(score, succeeded)], "SUCCEEDED"),
            ("둘 다 성공", [(vector, succeeded), (score, succeeded)], "SUCCEEDED"),
            ("벡터 실패", [(vector, failed), (score, succeeded)], "FAILED"),
            ("점수 실패", [(vector, succeeded), (score, failed)], "FAILED"),
            ("중간 점수만 실패", [(score, failed), (score, succeeded)], "SUCCEEDED"),
            ("점수를 안 매김", [], "FAILED"),
        )
        for name, runs, expected in cases:
            with self.subTest(name):
                self.query("DELETE FROM recommend_request RETURNING 1")
                # 요청 전의 성공은 세지 않음
                self.run_job(score, succeeded)
                self.request()
                claim_requests(DSN)
                for job_name, status in runs:
                    self.run_job(job_name, status)

                finish_requests(DSN, True)

                self.assertEqual(self.statuses(), {ACTIVE: expected})

    def test_점수는_내_몫이_실패했을_때만_실패로_남긴다(self):
        failed_for = {str(SUSPENDED): "ValueError"}
        cases = (
            ({"failed": failed_for, "error_type": None}, "SUCCEEDED", "FAILED"),
            ({"failed": failed_for, "error_type": "DataError"}, "FAILED", "FAILED"),
            # 메모리가 모자라 아무도 계산하지 않음
            ({"failed": {}, "error_type": None}, "FAILED", "FAILED"),
        )
        for metrics, mine, other in cases:
            with self.subTest(metrics):
                self.query("DELETE FROM recommend_request RETURNING 1")
                self.request()
                self.request(SUSPENDED)
                claim_requests(DSN)
                self.run_job(score_job.JOB_NAME, RunStatus.FAILED, **metrics)

                finish_requests(DSN, True)

                self.assertEqual(self.statuses(), {ACTIVE: mine, SUSPENDED: other})

    def test_기록을_남기기_전에_죽은_계산이_있으면_실패로_남긴다(self):
        self.request()
        claim_requests(DSN)
        self.run_job(score_job.JOB_NAME, RunStatus.SUCCEEDED)

        finish_requests(DSN, False)

        self.assertEqual(self.statuses(), {ACTIVE: "FAILED"})

    def test_강제로_끝난_계산은_실패로_남긴다(self):
        self.request()
        claim_requests(DSN)
        start_run(DSN, score_job.JOB_NAME)
        self.assertTrue(close_open_runs(DSN, score_job.JOB_NAME))
        self.assertFalse(close_open_runs(DSN, score_job.JOB_NAME))

        finish_requests(DSN, True)

        self.assertEqual(self.statuses(), {ACTIVE: "FAILED"})

    def test_계산하는_사이_새로_누른_요청은_끝내지_않는다(self):
        self.request()
        claim_requests(DSN)
        self.request(SUSPENDED)
        self.run_job(score_job.JOB_NAME, RunStatus.SUCCEEDED)

        finish_requests(DSN, True)

        self.assertEqual(self.statuses(), {ACTIVE: "SUCCEEDED", SUSPENDED: "WAITING"})


if __name__ == "__main__":
    unittest.main()
