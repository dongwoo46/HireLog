# tests/crawl_tests/test_scheduler.py

import unittest
from datetime import datetime, timedelta
from unittest import mock

import psycopg

from crawl import scheduler
from crawl.relay_client import RelayUnavailableError
from crawl.scheduler import next_run_after, run_forever


class NextRunAfterTest(unittest.TestCase):
    def test_다음_정각이다(self):
        cases = (
            (datetime(2026, 12, 16, 7, 59, 59), datetime(2026, 12, 16, 8, 0)),
            (datetime(2026, 12, 16, 8, 0), datetime(2026, 12, 16, 9, 0)),
            (datetime(2026, 12, 16, 12, 30), datetime(2026, 12, 16, 13, 0)),
        )
        for now, expected in cases:
            with self.subTest(now=now):
                self.assertEqual(next_run_after(now), expected)

    def test_밤에도_돈다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 16, 2, 10)), datetime(2026, 12, 16, 3, 0)
        )

    def test_월말_23시_뒤는_다음_날_0시다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 31, 23, 0)), datetime(2027, 1, 1, 0, 0)
        )


class RunScheduledTest(unittest.TestCase):
    def setUp(self):
        self.relay = self._patch("pick_relay", return_value="http://relay:8899")
        self._patch("read_dsn", return_value="dsn")
        self.targets = self._patch("fetch_detail_targets", return_value=["url"])
        self.companies = self._patch("fetch_company_targets", return_value=[])
        self.rechecks = self._patch("fetch_recheck_targets", return_value=[])
        self.crawl = self._patch("run", return_value=0)
        self.seed = self._patch("seed_chosen_companies")

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(scheduler, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def test_준비되면_수집한다(self):
        scheduler.run_scheduled(False)

        self.crawl.assert_called_once_with(False)

    def test_중계기가_모두_꺼져_있으면_기록_없이_건너뛴다(self):
        self.relay.side_effect = RelayUnavailableError("off")

        with self.assertLogs("crawl.scheduler", level="WARNING"):
            self.assertEqual(scheduler.run_scheduled(True), 0)

        self.crawl.assert_not_called()

    def test_본문만_읽는_시각에_읽을_공고가_없으면_건너뛴다(self):
        self.targets.return_value = []

        self.assertEqual(scheduler.run_scheduled(False), 0)

        self.crawl.assert_not_called()

    def test_남은_본문이_없어도_읽을_회사가_있으면_수집한다(self):
        self.targets.return_value = []
        self.companies.return_value = ["company"]

        scheduler.run_scheduled(False)

        self.crawl.assert_called_once_with(False)

    def test_다시_확인할_공고만_있어도_수집한다(self):
        self.targets.return_value = []
        self.rechecks.return_value = ["posting"]

        scheduler.run_scheduled(False)

        self.crawl.assert_called_once_with(False)

    def test_목록을_읽는_시각에는_남은_본문이_없어도_수집한다(self):
        self.targets.return_value = []

        scheduler.run_scheduled(True)

        self.crawl.assert_called_once_with(True)

    def test_원티드를_건너뛰거나_실패해도_정부_출처를_읽는다(self):
        gov = self._patch("run_gov_source")
        self.relay.side_effect = RelayUnavailableError("off")
        with self.assertLogs("crawl.scheduler", level="WARNING"):
            self.assertEqual(scheduler.run_hourly(True), 0)

        self.relay.side_effect = None
        self.crawl.side_effect = RuntimeError("boom")
        with self.assertRaises(RuntimeError):
            scheduler.run_hourly(True)

        self.assertEqual(
            [call.args[0].code for call in gov.call_args_list],
            ["NPS", "FSC", "DART", "VENTURE"] * 2,
        )

    def test_고른_사업장을_만든_뒤에_정부_출처를_읽는다(self):
        calls = []
        self.seed.side_effect = calls.append
        self._patch(
            "run_gov_source", side_effect=lambda source: calls.append(source.code)
        )

        scheduler.run_hourly(False)

        self.assertEqual(calls, ["dsn", "NPS", "FSC", "DART", "VENTURE"])

    def test_고른_사업장을_못_만들어도_정부_출처를_읽고_종류만_남긴다(self):
        gov = self._patch("run_gov_source")
        self.seed.side_effect = psycopg.OperationalError("s3cret")

        with self.assertLogs("crawl.scheduler", level="ERROR") as logs:
            scheduler.run_hourly(False)

        self.assertEqual(gov.call_count, 4)
        self.assertNotIn("s3cret", "".join(logs.output))

    def test_정부_출처가_실패해도_원티드_결과를_돌려준다(self):
        gov = self._patch("run_gov_source", side_effect=ValueError("s3cret"))

        with self.assertLogs("crawl.scheduler", level="ERROR") as logs:
            self.assertEqual(scheduler.run_hourly(False), 0)

        # 앞 출처가 실패해도 다음 출처를 읽음
        self.assertEqual(gov.call_count, 4)
        self.assertNotIn("s3cret", "".join(logs.output))

    def test_예외_메시지는_로그에_남기지_않는다(self):
        with self.assertLogs("crawl.scheduler", level="ERROR") as logs:
            scheduler._run_job_safely(mock.Mock(side_effect=ValueError("s3cret")), True)

        self.assertNotIn("s3cret", "".join(logs.output))
        self.assertTrue(all(record.exc_info is None for record in logs.records))


class _Clock:
    def __init__(self, start):
        self.now = start

    def __call__(self):
        return self.now


class _FakeStop:
    """multiprocessing.Event 대역. wait 마다 시계를 앞으로 돌린다."""

    def __init__(self, clock, max_waits, early_by_first=timedelta(0)):
        self._clock = clock
        self._max_waits = max_waits
        self._early_by_first = early_by_first
        self._waits = 0
        self._stopped = False

    def is_set(self):
        return self._stopped

    def wait(self, timeout):
        self._waits += 1
        if self._waits > self._max_waits:
            self._stopped = True
            return True
        advance = timedelta(seconds=timeout)
        if self._waits == 1:
            advance -= self._early_by_first
        self._clock.now += advance
        return False


class RunForeverTest(unittest.TestCase):
    def test_매시간_실행하고_목록은_4시간마다_읽는다(self):
        clock = _Clock(datetime(2026, 12, 16, 7, 0))
        calls = []

        run_forever(
            _FakeStop(clock, max_waits=5),
            job=lambda read_lists: calls.append((clock.now.hour, read_lists)) or 0,
            now_fn=clock,
        )

        self.assertEqual(
            calls, [(8, True), (9, False), (10, False), (11, False), (12, True)]
        )

    def test_예정보다_일찍_깨면_실행하지_않고_다시_기다린다(self):
        clock = _Clock(datetime(2026, 12, 16, 7, 0))
        calls = []

        run_forever(
            _FakeStop(clock, max_waits=2, early_by_first=timedelta(seconds=1)),
            job=lambda read_lists: calls.append(clock.now) or 0,
            now_fn=clock,
        )

        # 첫 깨움은 07:59:59 라 건너뛰고, 둘째 깨움에 08:00 한 번만 실행한다
        self.assertEqual(calls, [datetime(2026, 12, 16, 8, 0)])

    def test_작업이_예외를_던져도_다음_주기에_다시_실행한다(self):
        clock = _Clock(datetime(2026, 12, 16, 7, 0))
        calls = []

        def job(read_lists):
            calls.append(clock.now)
            if len(calls) == 1:
                raise RuntimeError("boom")
            return 0

        run_forever(_FakeStop(clock, max_waits=2), job=job, now_fn=clock)

        self.assertEqual(len(calls), 2)

    def test_이미_중지됐으면_실행하지_않는다(self):
        clock = _Clock(datetime(2026, 12, 16, 7, 0))
        stop = _FakeStop(clock, max_waits=0)
        stop._stopped = True
        calls = []

        run_forever(stop, job=lambda read_lists: calls.append(1) or 0, now_fn=clock)

        self.assertEqual(calls, [])


if __name__ == "__main__":
    unittest.main()
