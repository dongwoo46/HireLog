# tests/recommend_tests/test_recommend_scheduler.py

import multiprocessing
import os
import signal
import subprocess
import sys
import time
import unittest
from datetime import datetime, timedelta
from unittest import mock

import psycopg

from recommend import scheduler
from recommend.scheduler import (
    ComputeJob,
    next_run_after,
    run_forever,
    run_in_child,
    run_jobs,
)


# spawn 이 이름으로 찾으므로 모듈 최상위에 둠
def finish_well():
    pass


def exit_with_error():
    sys.exit(1)


def get_killed():
    os.kill(os.getpid(), signal.SIGKILL)


def never_finish():
    time.sleep(60)


def job(target):
    return ComputeJob("recommend-score", "SCORE_CRASHED", "추천 점수", target)


class RecommendSchedulerTest(unittest.TestCase):
    def test_10분마다_확인한다(self):
        cases = (
            (datetime(2026, 12, 27, 7, 39, 59), datetime(2026, 12, 27, 7, 40)),
            (datetime(2026, 12, 27, 7, 40), datetime(2026, 12, 27, 7, 50)),
            (datetime(2026, 12, 31, 23, 55), datetime(2027, 1, 1, 0, 0)),
        )
        for now, expected in cases:
            with self.subTest(now=now):
                self.assertEqual(next_run_after(now), expected)

    def run_for(self, seconds, job, answer):
        """10초씩 흐르는 시계로 seconds 만큼 돌림. 7시 38분에 시작."""
        started = datetime(2026, 12, 27, 7, 38)
        clock = [started]

        def wait(timeout):
            clock[0] += timedelta(seconds=timeout)
            return clock[0] > started + timedelta(seconds=seconds)

        run_forever(mock.Mock(wait=wait), job, answer, now_fn=lambda: clock[0])

    def test_한_번_실패해도_다음_시각에_다시_돈다(self):
        job = mock.Mock(side_effect=OSError("spawn failed"))

        with self.assertLogs("recommend.scheduler", level="ERROR"):
            self.run_for(13 * 60, job, mock.Mock())

        self.assertEqual(
            [call.args[0] for call in job.call_args_list],
            [datetime(2026, 12, 27, 7, 40), datetime(2026, 12, 27, 7, 50)],
        )

    def test_그_사이에는_10초마다_요청을_보고_실패해도_계속_본다(self):
        answer = mock.Mock(side_effect=[OSError("no memory"), *[None] * 20])

        with self.assertLogs("recommend.scheduler", level="ERROR"):
            self.run_for(60, mock.Mock(), answer)

        self.assertEqual(answer.call_count, 6)


class RunInChildTest(unittest.TestCase):
    def setUp(self):
        self.close = self._patch("close_open_runs")
        self._patch("read_dsn", return_value="dsn")
        self.stop = multiprocessing.get_context("spawn").Event()

    def _patch(self, name, *args, **kwargs):
        patcher = mock.patch.object(scheduler, name, *args, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def assert_crash_reported(self, target):
        with self.assertLogs("recommend.scheduler", level="ERROR"):
            self.assertFalse(run_in_child(self.stop, job(target)))
        dsn, job_name, incident = self.close.call_args.args
        self.assertEqual((dsn, job_name), ("dsn", "recommend-score"))
        self.assertEqual(incident.type, "SCORE_CRASHED")
        self.assertIn("추천 점수", incident.message)
        return incident

    def test_잘_끝나면_아무것도_고치지_않는다(self):
        self.assertTrue(run_in_child(self.stop, job(finish_well)))

        self.close.assert_not_called()

    def test_강제로_끝난_계산을_장애로_올린다(self):
        self.assertEqual(
            self.assert_crash_reported(get_killed).detail["exit_code"], -signal.SIGKILL
        )
        self.assertEqual(
            self.assert_crash_reported(exit_with_error).detail["exit_code"], 1
        )

    def test_벡터가_강제로_끝나면_그_안에서_매기던_점수_실행도_닫는다(self):
        vectors = ComputeJob(
            "recommend-vector", "VECTOR_CRASHED", "공고 벡터", get_killed
        )

        with self.assertLogs("recommend.scheduler", level="ERROR"):
            run_in_child(self.stop, vectors)

        closed = [call.args[1:] for call in self.close.call_args_list]
        self.assertEqual(closed[0], ("recommend-score",))
        self.assertEqual(closed[1][0], "recommend-vector")

    def test_시간을_넘기면_끝내고_장애로_올린다(self):
        self._patch("_MAX_RUN_SECONDS", 1)

        incident = self.assert_crash_reported(never_finish)

        self.assertTrue(incident.detail["timed_out"])

    def test_프로세스를_못_띄워도_장애로_올린다(self):
        context = mock.Mock()
        context.Process.return_value.start.side_effect = OSError("no memory")
        with mock.patch.object(
            scheduler.multiprocessing, "get_context", return_value=context
        ):
            self.assert_crash_reported(finish_well)

    def test_종료_신호가_오면_장애_없이_실행만_닫는다(self):
        self.stop.set()

        run_in_child(self.stop, job(never_finish))

        self.assertIsNone(self.close.call_args.args[2])

    def test_벡터가_실패해도_이어서_점수를_매긴다(self):
        jobs = (job(exit_with_error), job(finish_well))
        with (
            mock.patch.object(scheduler, "JOBS", jobs),
            mock.patch.object(scheduler, "run_in_child") as run,
        ):
            run.side_effect = [False, True, True, True]
            self.assertFalse(run_jobs(self.stop))
            self.assertEqual([call.args[1] for call in run.call_args_list], list(jobs))
            self.assertTrue(run_jobs(self.stop))
            self.stop.set()
            self.assertFalse(run_jobs(self.stop))

        self.assertEqual(run.call_count, 4)
        self.assertEqual(
            [(item.name, item.crashed) for item in scheduler.JOBS],
            [
                ("recommend-vector", "VECTOR_CRASHED"),
                ("recommend-score", "SCORE_CRASHED"),
            ],
        )

    def test_꺼지며_남긴_실행이_있을_때만_닫고_장애로_올린다(self):
        self.close.return_value = False
        scheduler.report_interrupted()
        self.assertTrue(all(len(call.args) == 2 for call in self.close.call_args_list))

        self.close.side_effect = lambda _dsn, name, *_: name == "recommend-vector"
        with self.assertLogs("recommend.scheduler", level="ERROR"):
            scheduler.report_interrupted()

        raised = [call.args[2] for call in self.close.call_args_list if call.args[2:]]
        self.assertEqual([incident.type for incident in raised], ["VECTOR_CRASHED"])
        self.assertIn("수집기가 꺼짐", raised[0].message)

    def test_남은_실행_확인이_어떻게_실패해도_스케줄러는_돈다(self):
        self._patch("ensure_kst", return_value=True)
        run = self._patch("run_forever")
        failures = (
            psycopg.OperationalError("password=secret"),
            ValueError("invalid DB port"),
            OSError("network is unreachable"),
        )

        for failure in failures:
            with self.subTest(failure=type(failure).__name__):
                run.reset_mock()
                self.close.side_effect = failure
                with self.assertLogs("recommend.scheduler", level="ERROR") as logs:
                    scheduler.run_scheduler_process(self.stop)

                run.assert_called_once()
                self.assertNotIn("secret", str(logs.output))

    def test_켜질_때_남은_실행을_먼저_확인하고_돌기_시작한다(self):
        self._patch("ensure_kst", return_value=True)
        calls = mock.Mock()
        self._patch("report_interrupted", new=calls.report_interrupted)
        self._patch("run_forever", new=calls.run_forever)

        scheduler.run_scheduler_process(self.stop)

        self.assertEqual(
            [name for name, *_ in calls.mock_calls],
            ["report_interrupted", "run_forever"],
        )

    def test_장애를_저장하지_못해도_다음_시각을_기다린다(self):
        self.close.side_effect = psycopg.OperationalError("password=secret")

        with self.assertLogs("recommend.scheduler", level="ERROR") as logs:
            run_in_child(self.stop, job(exit_with_error))

        self.assertIn("[RECOMMEND_CRASH_NOT_RECORDED]", str(logs.output))
        self.assertNotIn("secret", str(logs.output))


class TickTest(unittest.TestCase):
    def setUp(self):
        self.stop = mock.Mock()
        self.all_jobs = self._patch("run_jobs")
        self.child = self._patch("run_in_child")
        self.has_new = self._patch("has_new_signals", return_value=False)
        self.ticker = scheduler.Ticker(self.stop, datetime(2026, 12, 27, 7, 25))
        self._patch("read_dsn", return_value="dsn")

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(scheduler, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def tick(self, minute, hour=7):
        self.ticker(datetime(2026, 12, 27, hour, minute))

    def test_매시_40분에는_모두_계산한다(self):
        self.tick(40)

        self.all_jobs.assert_called_once_with(self.stop)
        self.has_new.assert_not_called()

    def test_그_사이에는_새_평점이_있을_때만_점수를_다시_계산한다(self):
        self.tick(40)
        self.all_jobs.reset_mock()
        self.tick(50)
        self.child.assert_not_called()

        self.has_new.return_value = True
        self.tick(0, hour=8)

        self.child.assert_called_once_with(self.stop, scheduler.SCORE_JOB)
        self.all_jobs.assert_not_called()

    def test_앞_계산이_40분을_넘겨도_모두_계산하는_회차를_빠뜨리지_않는다(self):
        self.tick(50)
        self.assertEqual(self.all_jobs.call_count, 1)

        self.tick(30, hour=8)
        self.assertEqual(self.all_jobs.call_count, 1)
        self.tick(40, hour=8)
        self.assertEqual(self.all_jobs.call_count, 2)

    def test_확인하지_못하면_다음_시각을_기다린다(self):
        self.has_new.side_effect = psycopg.OperationalError("password=secret")

        with self.assertLogs("recommend.scheduler", level="ERROR") as logs:
            self.tick(30)

        self.child.assert_not_called()
        self.assertNotIn("secret", str(logs.output))


class AnswerRequestsTest(unittest.TestCase):
    def setUp(self):
        self.stop = mock.Mock(is_set=mock.Mock(return_value=False))
        self.calls = mock.Mock()
        self.calls.claim_requests.return_value = True
        for name in ("claim_requests", "run_jobs", "finish_requests"):
            self._patch(name, new=getattr(self.calls, name))
        self._patch("read_dsn", return_value="dsn")

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(scheduler, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def answer(self):
        scheduler.answer_requests(self.stop)
        return [call[0] for call in self.calls.mock_calls]

    def test_누른_회원이_있으면_모두_계산하고_끝냄을_남긴다(self):
        self.calls.run_jobs.return_value = False

        self.assertEqual(
            self.answer(), ["claim_requests", "run_jobs", "finish_requests"]
        )
        self.calls.finish_requests.assert_called_once_with("dsn", False)

    def test_누른_회원이_없으면_계산하지_않는다(self):
        self.calls.claim_requests.return_value = False

        self.assertEqual(self.answer(), ["claim_requests"])

    def test_끄는_중이면_끝냄을_남기지_않는다(self):
        self.stop.is_set.return_value = True

        self.assertEqual(self.answer(), ["claim_requests", "run_jobs"])

    def test_DB_가_끊겨도_스케줄러는_계속_돌고_비밀번호를_남기지_않는다(self):
        self.calls.claim_requests.side_effect = psycopg.OperationalError(
            "password=secret"
        )

        with self.assertLogs("recommend.scheduler", level="ERROR") as logs:
            self.answer()

        self.assertNotIn("secret", str(logs.output))


class ComputeTest(unittest.TestCase):
    def test_글을_읽는_사이의_점수도_같은_DB_로_매긴다(self):
        vectors, scores = mock.Mock(), mock.Mock()
        vectors.run_vectors.side_effect = lambda _dsn, on_chunk: on_chunk()
        with (
            mock.patch.dict(
                sys.modules,
                {
                    "recommend.vector_runner": vectors,
                    "recommend.score_runner": scores,
                },
            ),
            mock.patch("utils.logger.setup_logging"),
            mock.patch.object(scheduler, "read_dsn", return_value="dsn"),
            mock.patch.object(scheduler, "ensure_kst"),
            mock.patch.object(scheduler.os, "nice"),
        ):
            scheduler.compute_vectors()

        scores.run_scores.assert_called_once_with("dsn")

    def test_DB_오류로_못_끝내면_0이_아닌_종료코드를_준다(self):
        runner = mock.Mock()
        runner.run_vectors.side_effect = psycopg.OperationalError("password=secret")
        with (
            mock.patch.dict(
                sys.modules,
                {
                    "recommend.vector_runner": runner,
                    "recommend.score_runner": mock.Mock(),
                },
            ),
            mock.patch("utils.logger.setup_logging"),
            mock.patch.object(scheduler, "read_dsn", return_value="dsn"),
            mock.patch.object(scheduler, "ensure_kst"),
            mock.patch.object(scheduler.os, "nice"),
            self.assertLogs("recommend.scheduler", level="ERROR"),
            self.assertRaises(SystemExit) as raised,
        ):
            scheduler.compute_vectors()

        self.assertEqual(raised.exception.code, 1)


class SchedulerImportTest(unittest.TestCase):
    def test_기다리는_프로세스는_numpy_를_읽지_않는다(self):
        code = "import sys, recommend.scheduler; sys.exit('numpy' in sys.modules)"

        self.assertEqual(
            subprocess.run([sys.executable, "-c", code], check=False).returncode, 0
        )


if __name__ == "__main__":
    unittest.main()
