# tests/recommend_tests/test_main_schedulers.py

import logging
import multiprocessing
import os
import sys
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


class WorkerCrashTest(unittest.TestCase):
    """워커 프로세스가 오류로 끝난 것이 종료코드에 남아야 함"""

    def setUp(self):
        self.setup = mock.MagicMock(instance_id="abc", ocr_grpc_port=1)
        self.producer = mock.Mock()
        modules = {
            name: mock.MagicMock()
            for name in (
                "worker.ocr_kafka_worker",
                "worker.text_kafka_worker",
                "worker.url_kafka_worker",
                "ocr.engine",
                "ocr.grpc.ocr_server",
            )
        }
        self.server = modules["ocr.grpc.ocr_server"].OcrGrpcServer.return_value
        for patcher in (
            mock.patch.dict(sys.modules, modules),
            mock.patch.dict(os.environ),
            mock.patch.object(main_kafka, "_init_process_logging"),
            mock.patch.object(main_kafka, "setup_logging"),
        ):
            patcher.start()
            self.addCleanup(patcher.stop)

    def run_crashing(self, run, *created):
        create = mock.patch.object(main_kafka, "_create_worker", side_effect=created)
        with create, self.assertLogs("process", level="ERROR") as logs:
            with self.assertRaisesRegex(RuntimeError, "broken"):
                run(mock.Mock(), self.setup)
        self.assertIn("Process crashed", str(logs.output))

    def test_OCR_워커가_돌다가_죽으면_정리하고_다시_던진다(self):
        worker = mock.Mock(run=mock.Mock(side_effect=RuntimeError("broken")))

        self.run_crashing(main_kafka._run_ocr_process, (worker, self.producer))

        self.server.stop.assert_called_once_with()
        self.producer.close.assert_called_once_with()

    def test_워커를_못_만들어도_원래_오류가_남는다(self):
        self.run_crashing(main_kafka._run_ocr_process, RuntimeError("broken"))
        self.run_crashing(main_kafka._run_text_url_process, RuntimeError("broken"))

    def test_두_번째_워커를_못_만들면_첫_producer_를_닫는다(self):
        self.run_crashing(
            main_kafka._run_text_url_process,
            (mock.Mock(), self.producer),
            RuntimeError("broken"),
        )

        self.producer.close.assert_called_once_with()


class WaitUntilStoppedTest(unittest.TestCase):
    def test_워커가_모두_죽으면_기다리지_않고_끝낸다(self):
        dead = mock.Mock(is_alive=mock.Mock(return_value=False))

        with self.assertLogs(main_kafka.logger, level="WARNING"):
            main_kafka._wait_until_stopped([dead, dead], multiprocessing.Event())


if __name__ == "__main__":
    unittest.main()
