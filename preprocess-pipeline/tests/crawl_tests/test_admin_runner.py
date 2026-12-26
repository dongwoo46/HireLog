# tests/crawl_tests/test_admin_runner.py

import unittest

from crawl import main
from crawl.admin_runner import AdminCrawlRunner, StartOutcome


class _Clock:
    def __init__(self, now: float = 1000.0):
        self.now = now

    def __call__(self) -> float:
        return self.now


def _runner(run_fn, clock, min_interval=600, deferred=None):
    """deferred 가 리스트면 실행을 바로 하지 않고 담아 둔다(실행 중 상태를 만들기 위해)."""

    def spawn(task):
        if deferred is None:
            task()
        else:
            deferred.append(task)

    return AdminCrawlRunner(
        run_fn=run_fn,
        min_interval_seconds=min_interval,
        monotonic=clock,
        wall_clock=lambda: 1_700_000_000.0,
        spawn=spawn,
    )


class AdminCrawlRunnerTest(unittest.TestCase):

    def test_시작_전에는_IDLE_이다(self):
        runner = _runner(lambda: main.EXIT_OK, _Clock())
        status = runner.status()
        self.assertEqual(status.state, "IDLE")
        self.assertIsNone(status.exit_code)
        self.assertEqual(status.retry_after_seconds, 0)

    def test_처음_시작하면_STARTED_이고_수집이_한_번_호출된다(self):
        calls = []
        runner = _runner(lambda: calls.append(1) or main.EXIT_OK, _Clock())
        self.assertEqual(runner.start().outcome, StartOutcome.STARTED)
        self.assertEqual(len(calls), 1)

    def test_실행_중에_다시_시작하면_ALREADY_RUNNING_이고_수집은_한_번만_돈다(self):
        calls = []
        deferred = []
        runner = _runner(
            lambda: calls.append(1) or main.EXIT_OK, _Clock(), deferred=deferred
        )
        self.assertEqual(runner.start().outcome, StartOutcome.STARTED)
        self.assertEqual(runner.status().state, "RUNNING")

        self.assertEqual(runner.start().outcome, StartOutcome.ALREADY_RUNNING)

        deferred[0]()
        self.assertEqual(len(calls), 1)

    def test_끝난_직후_다시_시작하면_COOLDOWN_이고_남은_초를_알려준다(self):
        clock = _Clock()
        runner = _runner(lambda: main.EXIT_OK, clock, min_interval=600)
        runner.start()

        clock.now += 100
        result = runner.start()

        self.assertEqual(result.outcome, StartOutcome.COOLDOWN)
        self.assertEqual(result.retry_after_seconds, 500)
        self.assertEqual(runner.status().retry_after_seconds, 500)

    def test_간격이_지나면_다시_시작할_수_있다(self):
        clock = _Clock()
        calls = []
        runner = _runner(
            lambda: calls.append(1) or main.EXIT_OK, clock, min_interval=600
        )
        runner.start()

        clock.now += 600
        self.assertEqual(runner.start().outcome, StartOutcome.STARTED)
        self.assertEqual(len(calls), 2)

    def test_종료_코드가_상태로_옮겨진다(self):
        cases = {
            main.EXIT_OK: "SUCCEEDED",
            main.EXIT_BLOCKED: "BLOCKED",
            main.EXIT_CONFIG: "CONFIG_ERROR",
            main.EXIT_FAILED: "FAILED",
        }
        for exit_code, expected_state in cases.items():
            with self.subTest(exit_code=exit_code):
                runner = _runner(lambda code=exit_code: code, _Clock())
                runner.start()
                status = runner.status()
                self.assertEqual(status.state, expected_state)
                self.assertEqual(status.exit_code, exit_code)

    def test_알_수_없는_종료_코드는_FAILED_로_본다(self):
        runner = _runner(lambda: 99, _Clock())
        runner.start()
        self.assertEqual(runner.status().state, "FAILED")
        self.assertEqual(runner.status().exit_code, 99)

    def test_수집이_예외를_던지면_FAILED_이고_다음_시작은_간격_뒤에_허용된다(self):
        clock = _Clock()

        def boom():
            raise RuntimeError("connect failed, sensitive detail in message")

        runner = _runner(boom, clock, min_interval=600)
        runner.start()

        status = runner.status()
        self.assertEqual(status.state, "FAILED")
        self.assertIsNone(status.exit_code)
        self.assertEqual(runner.start().outcome, StartOutcome.COOLDOWN)

    def test_예외_메시지의_비밀번호를_로그에_남기지_않는다(self):
        secret = "s3cret"

        def boom():
            raise RuntimeError(f"connect failed, detail {secret}")

        runner = _runner(boom, _Clock())
        with self.assertLogs("crawl.admin_runner", level="ERROR") as logs:
            runner.start()

        output = "\n".join(logs.output) + "".join(
            str(record.exc_info) for record in logs.records
        )
        self.assertNotIn(secret, output)
        self.assertTrue(all(record.exc_info is None for record in logs.records))

    def test_시각은_시작과_종료_시각을_알려준다(self):
        runner = _runner(lambda: main.EXIT_OK, _Clock())
        runner.start()
        status = runner.status()
        self.assertEqual(status.started_at_millis, 1_700_000_000_000)
        self.assertEqual(status.finished_at_millis, 1_700_000_000_000)


if __name__ == "__main__":
    unittest.main()
