# tests/preprocess_tests/test_url_worker_message_size.py

import sys
import unittest
from unittest import mock

from common.exceptions import ErrorCategory, ProcessingError
from domain.job_source import JobSource
from inputs.kafka_jd_preprocess_input import KafkaJdPreprocessInput

# 시험 환경에 없는 gRPC. 크기 시험에는 쓰지 않음
with mock.patch.dict(sys.modules, {"ocr.grpc.ocr_client": mock.MagicMock()}):
    from preprocess.worker.kafka.kafka_jd_preprocess_url_worker import KafkaJdPreprocessUrlWorker


def _execute(lines: list[str]):
    worker = KafkaJdPreprocessUrlWorker.__new__(KafkaJdPreprocessUrlWorker)
    worker.pipeline = mock.Mock(process=mock.Mock(return_value={
        "canonical_map": {"responsibilities": lines},
        "document_meta": None,
    }))
    request = mock.Mock(
        spec=KafkaJdPreprocessInput,
        request_id="r1",
        brand_name="회사",
        position_name="백엔드",
        source=JobSource.URL,
        url="https://example.com/jobs/1",
    )
    return worker.execute(request)


class UrlWorkerMessageSizeTest(unittest.TestCase):

    def test_본문이_메시지_한도를_넘으면_다시_시도하지_않는_실패로_끝낸다(self):
        # 한글 1자 3바이트. 글자 수가 아니라 바이트로 재야 걸림
        lines = ["가" * 1000] * 200

        with self.assertRaises(ProcessingError) as raised:
            _execute(lines)

        self.assertEqual(raised.exception.category, ErrorCategory.PERMANENT)
        self.assertIn("본문이 너무 큼", raised.exception.message)

    def test_한도_안의_본문은_그대로_보낸다(self):
        lines = ["가" * 1000] * 100

        output = _execute(lines)

        self.assertEqual(output.canonical_map, {"responsibilities": lines})


if __name__ == "__main__":
    unittest.main()
