# tests/recommend_tests/test_score_runner.py

import unittest
from datetime import datetime
from typing import Any
from unittest import mock

import psycopg
from recommend_tests.test_salary_model import make_companies

from crawl.run_report import RunStatus
from crawl.run_repository import StartedRun
from recommend import score_runner
from recommend.score_runner import _Saved


class ScoreRunnerTest(unittest.TestCase):
    def setUp(self):
        self.members = self._patch("fetch_members", return_value=[1, 2])
        self.score = self._patch("_score_member", return_value=_Saved(3, False))
        self.finish = self._patch("finish_run")
        self.resolve = self._patch("resolve_incidents")
        self.vectors = self._patch("fetch_vectors", return_value={7: None})
        self.start = self._patch("start_run", return_value=StartedRun(9, False, 0))
        self.trained = self._patch("is_salary_trained_since", return_value=True)
        self.companies = self._patch("fetch_companies", return_value=[])
        self.save_model = self._patch("save_salary_model")
        self._patch("fetch_salary_model", return_value=None)
        self.memory = self._patch("available_memory_mb", return_value=8_000)

    def _patch(self, name, **kwargs) -> Any:
        patcher = mock.patch.object(score_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def finished(self):
        _, run_id, status, metrics, judgement = self.finish.call_args.args
        self.assertEqual(run_id, 9)
        return status, metrics, judgement

    def test_회원마다_계산하고_성공하면_장애를_닫는다(self):
        score_runner.run_scores("dsn")

        status, metrics, judgement = self.finished()
        self.assertEqual((status, metrics["changed"]), (RunStatus.SUCCEEDED, 6))
        self.assertEqual(judgement.found, [])
        self.assertCountEqual(
            judgement.healthy,
            [
                "SCORE_CRASHED",
                "MEMORY_LOW",
                "SCORE_FAILED",
                "SALARY_FAILED",
                "TASTE_REVERTED",
                "RUN_INTERRUPTED",
            ],
        )

    def test_회원이_없으면_기록하지_않고_열린_장애를_닫는다(self):
        self.members.return_value = []

        score_runner.run_scores("dsn")

        self.finish.assert_not_called()
        self.assertEqual(self.resolve.call_args.args[1], "recommend-score")

    def test_한_회원이_실패해도_나머지를_계산하고_값_없이_알린다(self):
        self.score.side_effect = [
            psycopg.DataError("salary=90000000"),
            _Saved(3, False),
        ]

        with self.assertLogs("recommend.score_runner", level="ERROR") as logs:
            score_runner.run_scores("dsn")

        status, metrics, judgement = self.finished()
        self.assertEqual((status, metrics["changed"]), (RunStatus.FAILED, 3))
        self.assertEqual(metrics["failed"], {1: "DataError"})
        self.assertEqual([item.type for item in judgement.found], ["SCORE_FAILED"])
        self.assertNotIn("90000000", str(judgement) + str(metrics) + str(logs.output))

    def test_재료를_못_읽으면_실패로_닫는다(self):
        self.vectors.side_effect = psycopg.OperationalError("password=secret")

        with self.assertLogs("recommend.score_runner", level="ERROR"):
            score_runner.run_scores("dsn")

        status, metrics, _ = self.finished()
        self.assertEqual(
            (status, metrics["error_type"]), (RunStatus.FAILED, "OperationalError")
        )

    def test_남은_메모리가_적으면_벡터를_읽지_않고_알린다(self):
        self.memory.return_value = score_runner.MIN_AVAILABLE_MB - 1

        score_runner.run_scores("dsn")

        self.vectors.assert_not_called()
        status, metrics, judgement = self.finished()
        self.assertEqual(status, RunStatus.FAILED)
        self.assertEqual([item.type for item in judgement.found], ["MEMORY_LOW"])
        self.assertEqual(metrics["available_before_mb"], self.memory.return_value)

    def test_연봉_학습이_실패해도_점수는_계산하고_알린다(self):
        now = datetime(2026, 12, 27, 6, 40)
        self._patch("datetime").now.return_value = now
        self.trained.return_value = False
        self.companies.return_value = make_companies(80)
        self.save_model.side_effect = psycopg.DataError("salary=90000000")

        with self.assertLogs("recommend.score_runner", level="ERROR") as logs:
            score_runner.run_scores("dsn")

        status, metrics, judgement = self.finished()
        self.assertEqual((status, metrics["changed"]), (RunStatus.SUCCEEDED, 6))
        self.assertEqual(metrics["salary_error_type"], "DataError")
        self.assertEqual([item.type for item in judgement.found], ["SALARY_FAILED"])
        self.assertNotIn("90000000", str(judgement) + str(metrics) + str(logs.output))

    def test_배운_취향을_되돌리면_회원_번호_없이_알린다(self):
        self.score.side_effect = [_Saved(3, False), _Saved(3, True)]

        score_runner.run_scores("dsn")

        status, metrics, judgement = self.finished()
        self.assertEqual((status, metrics["reverted"]), (RunStatus.SUCCEEDED, [2]))
        (incident,) = judgement.found
        self.assertEqual(incident.type, "TASTE_REVERTED")
        self.assertNotIn("2", incident.message)

    def test_계산하지_못한_회차는_되돌림을_해결로_닫지_않는다(self):
        self.vectors.side_effect = psycopg.OperationalError("down")

        with self.assertLogs("recommend.score_runner", level="ERROR"):
            score_runner.run_scores("dsn")

        self.assertNotIn("TASTE_REVERTED", self.finished()[2].healthy)

    def _train_at(self, hour):
        result = score_runner.ScoreResult()
        now = datetime(2026, 12, 27, hour, 40)
        score_runner._train_salary_daily("dsn", now, result)
        return result.salary

    def test_연봉_모델은_새벽_5시_뒤에_하루_한_번_학습한다(self):
        self.companies.return_value = make_companies(80)
        self.assertIsNone(self._train_at(6))

        self.trained.return_value = False
        self.assertIsNone(self._train_at(4))
        self.save_model.assert_not_called()

        salary: Any = self._train_at(5)
        self.assertEqual((salary["companies"], salary["is_used"]), (80, True))
        self.assertEqual(self.trained.call_args.args[1], datetime(2026, 12, 27, 5, 0))
        self.save_model.assert_called_once()

    def test_정답이_모자라면_모델을_남기지_않는다(self):
        self.trained.return_value = False
        self.companies.return_value = make_companies(10)

        self.assertIsNone(self._train_at(6))
        self.save_model.assert_not_called()


if __name__ == "__main__":
    unittest.main()
