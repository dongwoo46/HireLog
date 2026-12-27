# tests/recommend_tests/test_main_schedulers.py

import logging
import multiprocessing
import os
import unittest
from unittest import mock

import main_kafka


class EnabledSchedulersTest(unittest.TestCase):
    def names(self, **variables):
        with mock.patch.dict(os.environ, variables, clear=True):
            found = main_kafka._enabled_schedulers(multiprocessing.Event())
        return [process.name for process in found]

    def test_켠_스케줄러만_만든다(self):
        self.assertEqual(self.names(), [])
        self.assertEqual(
            self.names(CRAWL_SCHEDULE_ENABLED="true", RECOMMEND_SCHEDULE_ENABLED="no"),
            ["crawl-scheduler-process"],
        )
        self.assertEqual(
            self.names(
                CRAWL_SCHEDULE_ENABLED="true", RECOMMEND_SCHEDULE_ENABLED=" True "
            ),
            ["crawl-scheduler-process", "recommend-scheduler-process"],
        )


class CloseProducersTest(unittest.TestCase):
    def test_하나가_실패해도_나머지를_닫고_기록한다(self):
        broken, healthy = mock.Mock(), mock.Mock()
        broken.close.side_effect = RuntimeError("closed")

        with self.assertLogs("close", level="WARNING"):
            main_kafka._close_producers([broken, healthy], logging.getLogger("close"))

        healthy.close.assert_called_once_with()


if __name__ == "__main__":
    unittest.main()
