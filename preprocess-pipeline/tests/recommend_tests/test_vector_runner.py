# tests/recommend_tests/test_vector_runner.py

import unittest
from unittest import mock

import numpy as np
import psycopg

from crawl.run_report import RunStatus
from crawl.run_repository import StartedRun
from recommend import vector_runner
from recommend.vector_repository import VectorTarget


def target(number):
    return VectorTarget(
        number, "백엔드 개발자", "주문 서버를 개발하고 운영합니다", "", f"hash{number}"
    )


class VectorRunnerTest(unittest.TestCase):
    def setUp(self):
        self.fetch = self._patch(
            "fetch_vector_targets", side_effect=[[target(2), target(1)], []]
        )
        self.save = self._patch("save_vectors")
        self.finish = self._patch("finish_run")
        self.resolve = self._patch("resolve_incidents")
        self._patch("start_run", return_value=StartedRun(9, False, 0))
        self.memory = self._patch("available_memory_mb", return_value=4000)
        self.encoder = mock.Mock(side_effect=lambda lines: np.ones((len(lines), 2)))
        self.load = self._patch("load_encoder", return_value=self.encoder)

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(vector_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def finished(self):
        _, run_id, status, metrics, judgement = self.finish.call_args.args
        self.assertEqual(run_id, 9)
        return status, metrics, judgement

    def test_공고마다_구역별_줄을_저장한다(self):
        vector_runner.run_vectors("dsn")

        self.assertEqual(
            [call.args[2].job_summary_id for call in self.save.call_args_list], [2, 1]
        )
        lines = self.save.call_args_list[0].args[3]
        self.assertEqual(
            [(line.section, line.line_no) for line in lines],
            [("RESPONSIBILITY", 0), ("REQUIREMENT", 0)],
        )
        self.assertEqual(self.encoder.call_args.args[0][1], "백엔드 개발자")
        status, metrics, judgement = self.finished()
        self.assertEqual(
            (status, metrics["saved"], metrics["lines"]), (RunStatus.SUCCEEDED, 2, 4)
        )
        self.assertEqual(judgement.found, [])
        self.assertIn("VECTOR_FAILED", judgement.healthy)
        self.assertIn("VECTOR_CRASHED", judgement.healthy)

    def test_새_공고가_없으면_모델을_읽지_않고_기록하지_않는다(self):
        self.fetch.side_effect = [[]]

        vector_runner.run_vectors("dsn")

        self.load.assert_not_called()
        self.finish.assert_not_called()
        # 새 공고가 없는 시각에 회복하면 닫을 회차가 여기뿐
        self.resolve.assert_called_once()
        self.assertEqual(self.resolve.call_args.args[:2], ("dsn", "recommend-vector"))
        self.assertCountEqual(
            self.resolve.call_args.args[2],
            ["VECTOR_CRASHED", "MEMORY_LOW", "VECTOR_FAILED", "RUN_INTERRUPTED"],
        )

    def test_깨진_벡터는_저장하지_않고_그_공고만_실패로_남긴다(self):
        self.encoder.side_effect = [np.full((2, 2), np.nan), np.ones((2, 2))]

        with self.assertLogs("recommend.vector_runner", level="ERROR"):
            vector_runner.run_vectors("dsn")

        _, metrics, _ = self.finished()
        self.assertEqual((metrics["saved"], metrics["failed"]), (1, {2: "ValueError"}))

    def test_메모리가_모자라면_모델을_읽지_않고_알린다(self):
        self.memory.return_value = vector_runner.MIN_AVAILABLE_MB - 1

        vector_runner.run_vectors("dsn")

        self.load.assert_not_called()
        status, metrics, judgement = self.finished()
        self.assertEqual(status, RunStatus.FAILED)
        self.assertEqual(
            [incident.type for incident in judgement.found], ["MEMORY_LOW"]
        )
        self.assertEqual(
            metrics["available_before_mb"], vector_runner.MIN_AVAILABLE_MB - 1
        )
        # 메시지는 로그인 없이 보이는 장애 기록에 나감
        self.assertNotIn(
            str(vector_runner.MIN_AVAILABLE_MB - 1), judgement.found[0].message
        )
        self.assertEqual(judgement.healthy, [])

    def test_메모리를_잴_수_없는_기계에서는_그대로_계산한다(self):
        self.memory.return_value = None

        vector_runner.run_vectors("dsn")

        self.assertEqual(self.finished()[0], RunStatus.SUCCEEDED)

    def test_저장이_실패하면_비밀번호_없이_종류만_알린다(self):
        self.save.side_effect = [None, psycopg.OperationalError("password=secret")]

        vector_runner.run_vectors("dsn")

        status, metrics, judgement = self.finished()
        self.assertEqual((status, metrics["saved"]), (RunStatus.FAILED, 1))
        self.assertEqual(judgement.found[0].type, "VECTOR_FAILED")
        self.assertNotIn("secret", str(judgement.found) + str(metrics))

    def test_공고_하나가_실패해도_나머지를_저장하고_번호를_알린다(self):
        self.save.side_effect = [psycopg.DataError("password=secret"), None]

        with self.assertLogs("recommend.vector_runner", level="ERROR") as logs:
            vector_runner.run_vectors("dsn")

        self.assertEqual(logs.records[0].__dict__["job_summary_id"], 2)
        status, metrics, judgement = self.finished()
        self.assertEqual((status, metrics["saved"]), (RunStatus.SUCCEEDED, 1))
        self.assertEqual(metrics["failed"], {2: "DataError"})
        self.assertEqual(
            [(found.type, found.detail["failed"]) for found in judgement.found],
            [("VECTOR_FAILED", {2: "DataError"})],
        )
        self.assertNotIn("VECTOR_FAILED", judgement.healthy)

    def test_이번_회차에_다룬_공고는_다시_고르지_않는다(self):
        vector_runner.run_vectors("dsn")

        self.assertEqual(self.fetch.call_args.args[3], {1, 2})

    def test_읽을_공고가_남아_있으면_200건마다_점수를_매기게_한다(self):
        numbers = iter(range(1000, 0, -1))
        batches = [[target(next(numbers)) for _ in range(50)] for _ in range(8)]
        self.fetch.side_effect = [*batches, []]
        saved = []

        vector_runner.run_vectors("dsn", lambda: saved.append(self.save.call_count))

        # 마지막 묶음까지 읽은 뒤의 점수는 스케줄러가 이어서 매김
        self.assertEqual(saved, [200])
        self.assertEqual(self.finished()[1]["saved"], 400)

    def test_실패가_계속되면_회차를_멈춘다(self):
        numbers = iter(range(1000, 0, -1))
        self.fetch.side_effect = lambda *_: [target(next(numbers)) for _ in range(10)]
        self.save.side_effect = psycopg.DataError("broken")

        with self.assertLogs("recommend.vector_runner", level="ERROR"):
            vector_runner.run_vectors("dsn")

        status, metrics, _ = self.finished()
        self.assertEqual((status, len(metrics["failed"])), (RunStatus.FAILED, 20))


if __name__ == "__main__":
    unittest.main()
