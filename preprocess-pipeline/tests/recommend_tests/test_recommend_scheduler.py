# tests/recommend_tests/test_recommend_scheduler.py

import unittest
from datetime import datetime
from unittest import mock

from recommend.scheduler import next_run_after, run_forever


class RecommendSchedulerTest(unittest.TestCase):
    def test_매시_40분에_돈다(self):
        cases = (
            (datetime(2026, 12, 27, 7, 39, 59), datetime(2026, 12, 27, 7, 40)),
            (datetime(2026, 12, 27, 7, 40), datetime(2026, 12, 27, 8, 40)),
            (datetime(2026, 12, 31, 23, 50), datetime(2027, 1, 1, 0, 40)),
        )
        for now, expected in cases:
            with self.subTest(now=now):
                self.assertEqual(next_run_after(now), expected)

    def test_한_번_실패해도_다음_시각에_다시_돈다(self):
        stop = mock.Mock(wait=mock.Mock(return_value=False))
        stop.is_set.side_effect = lambda: len(calls) == 2
        times = iter(datetime(2026, 12, 27, hour, 40) for hour in range(1, 9))
        calls = []

        def job():
            calls.append(1)
            raise OSError("spawn failed")

        with self.assertLogs("recommend.scheduler", level="ERROR"):
            run_forever(stop, job, now_fn=lambda: next(times))

        self.assertEqual(len(calls), 2)


if __name__ == "__main__":
    unittest.main()
