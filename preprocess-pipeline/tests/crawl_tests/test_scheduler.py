# tests/crawl_tests/test_scheduler.py

import unittest
from datetime import datetime, timedelta

from crawl.scheduler import next_run_after, run_forever


class NextRunAfterTest(unittest.TestCase):

    def test_새벽이면_같은_날_08시다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 16, 7, 59, 59)),
            datetime(2026, 12, 16, 8, 0),
        )

    def test_08시_정각이면_같은_날_10시다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 16, 8, 0, 0)),
            datetime(2026, 12, 16, 10, 0),
        )

    def test_낮이면_다음_짝수_시각이다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 16, 12, 30)),
            datetime(2026, 12, 16, 14, 0),
        )

    def test_20시_정각이면_다음_날_08시다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 16, 20, 0, 0)),
            datetime(2026, 12, 17, 8, 0),
        )

    def test_자정_직전이면_다음_날_08시다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 16, 23, 59, 59)),
            datetime(2026, 12, 17, 8, 0),
        )

    def test_월말을_넘겨도_다음_날_08시다(self):
        self.assertEqual(
            next_run_after(datetime(2026, 12, 31, 21, 0)),
            datetime(2027, 1, 1, 8, 0),
        )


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

    def test_두_시간마다_실행하고_목록은_08시와_20시에만_읽는다(self):
        clock = _Clock(datetime(2026, 12, 16, 5, 0))
        calls = []

        run_forever(
            _FakeStop(clock, max_waits=8),
            job=lambda read_lists: calls.append((clock.now, read_lists)) or 0,
            now_fn=clock,
        )

        self.assertEqual(
            calls,
            [
                (datetime(2026, 12, 16, 8, 0), True),
                (datetime(2026, 12, 16, 10, 0), False),
                (datetime(2026, 12, 16, 12, 0), False),
                (datetime(2026, 12, 16, 14, 0), False),
                (datetime(2026, 12, 16, 16, 0), False),
                (datetime(2026, 12, 16, 18, 0), False),
                (datetime(2026, 12, 16, 20, 0), True),
                (datetime(2026, 12, 17, 8, 0), True),
            ],
        )

    def test_예정보다_일찍_깨면_실행하지_않고_다시_기다린다(self):
        clock = _Clock(datetime(2026, 12, 16, 5, 0))
        calls = []

        run_forever(
            _FakeStop(clock, max_waits=2, early_by_first=timedelta(seconds=1)),
            job=lambda read_lists: calls.append(clock.now) or 0,
            now_fn=clock,
        )

        # 첫 깨움은 07:59:59 라 건너뛰고, 둘째 깨움에 08:00 한 번만 실행한다
        self.assertEqual(calls, [datetime(2026, 12, 16, 8, 0)])

    def test_작업이_예외를_던져도_다음_주기에_다시_실행한다(self):
        clock = _Clock(datetime(2026, 12, 16, 5, 0))
        calls = []

        def job(read_lists):
            calls.append(clock.now)
            if len(calls) == 1:
                raise RuntimeError("boom")
            return 0

        run_forever(_FakeStop(clock, max_waits=2), job=job, now_fn=clock)

        self.assertEqual(len(calls), 2)

    def test_이미_중지됐으면_실행하지_않는다(self):
        clock = _Clock(datetime(2026, 12, 16, 5, 0))
        stop = _FakeStop(clock, max_waits=0)
        stop._stopped = True
        calls = []

        run_forever(stop, job=lambda read_lists: calls.append(1) or 0, now_fn=clock)

        self.assertEqual(calls, [])


if __name__ == "__main__":
    unittest.main()
