# tests/preprocess_tests/test_url_pipeline.py

import sys
import unittest
from unittest import mock

from inputs.jd_preprocess_input import JdPreprocessInput
from url.fetcher import BodyTooLargeError

# 시험 환경에 없는 gRPC. 읽기 순서 시험에는 쓰지 않음
with mock.patch.dict(sys.modules, {"ocr.grpc.ocr_client": mock.MagicMock()}):
    from preprocess.worker.pipeline.url_pipeline import UrlPipeline


class UrlPipelineFetchTest(unittest.TestCase):

    def test_너무_큰_본문은_브라우저로_다시_읽지_않는다(self):
        pipeline = UrlPipeline()
        pipeline.fetcher = mock.Mock(fetch=mock.Mock(side_effect=BodyTooLargeError("큼")))
        pipeline.dynamic_fetcher = mock.Mock()
        request = mock.Mock(spec=JdPreprocessInput, url="https://example.com/jobs/1", images=None)

        with self.assertRaises(BodyTooLargeError):
            pipeline.process(request)
        pipeline.dynamic_fetcher.fetch.assert_not_called()


if __name__ == "__main__":
    unittest.main()
