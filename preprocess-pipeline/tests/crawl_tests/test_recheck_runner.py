# tests/crawl_tests/test_recheck_runner.py

import unittest
from unittest import mock

import psycopg

from crawl import recheck_runner
from crawl.content_hash import content_hash
from crawl.recheck_repository import RecheckTarget
from crawl.wanted_collector import CollectBlockedError, DetailUnavailableError
from crawl.wanted_detail_parser import WantedDetail

_PAYLOAD = {"id": 1, "main_tasks": "업무", "status": "active"}


def _url(job_id):
    return f"https://www.wanted.co.kr/wd/{job_id}"


def _target(job_id, payload=None):
    detail = {"payload": payload or _PAYLOAD}
    return RecheckTarget(job_id * 10, _url(job_id), detail)


def _detail(job_id, **changes):
    return WantedDetail(_url(job_id), {**_PAYLOAD, **changes}, (), (), (), ())


class RecheckRunnerTest(unittest.TestCase):
    def setUp(self):
        self.fetch = self._patch("fetch_recheck_targets", return_value=[_target(1)])
        self.save = self._patch("save_checked")
        self.record_failure = self._patch("record_check_failure")
        self.gone = self._patch("record_gone")
        self.parse = self._patch("parse_wanted_detail", return_value=_detail(1))
        self.collect = self._patch("collect_details", side_effect=self._serve)
        self._patch("time")
        self.failures = {}
        self.result = recheck_runner.RecheckResult()

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(recheck_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def _serve(self, urls, on_html, on_failure):
        for url in urls:
            if url in self.failures:
                on_failure(url, self.failures[url])
            else:
                on_html(url, "<html></html>")

    def run_rechecks(self, other_read=False):
        recheck_runner.run_rechecks("dsn", 10, other_read, self.result)

    def saved(self):
        return self.save.call_args.args[2]

    def test_내용이_같으면_확인_시각만_남긴다(self):
        self.run_rechecks()

        self.assertFalse(self.saved().changed)
        self.assertFalse(self.saved().closed)
        self.assertEqual(self.saved().raw_hash, content_hash(_PAYLOAD))
        self.assertEqual((self.result.checked, self.result.changed), (1, 0))

    def test_내용이_바뀌면_새_원본을_남긴다(self):
        self.parse.return_value = _detail(1, main_tasks="바뀐 업무")

        self.run_rechecks()

        self.assertTrue(self.saved().changed)
        self.assertEqual(self.saved().record["payload"]["main_tasks"], "바뀐 업무")
        self.assertEqual(self.result.changed, 1)

    def test_원격_여부만_바뀌어도_새_원본을_남긴다(self):
        self.fetch.return_value = [_target(1, {**_PAYLOAD, "is_remote_work": False})]
        self.parse.return_value = _detail(1, is_remote_work=True)

        self.run_rechecks()

        self.assertTrue(self.saved().changed)

    def test_상태가_close_면_마감이다(self):
        self.parse.return_value = _detail(1, status="close")

        self.run_rechecks()

        self.assertTrue(self.saved().closed)
        self.assertFalse(self.saved().changed)
        self.assertEqual(self.result.closed, 1)

    def test_모르는_상태는_마감으로_바꾸지_않고_센다(self):
        self.parse.return_value = _detail(1, status="paused")

        self.run_rechecks()

        self.assertFalse(self.saved().closed)
        self.assertEqual(self.result.unknown_statuses, {"paused"})

    def test_다른_공고가_읽힌_회차의_404는_횟수를_센다(self):
        self.failures = {_url(1): DetailUnavailableError(404)}

        self.run_rechecks(other_read=True)

        self.gone.assert_called_once_with("dsn", [10])
        self.record_failure.assert_not_called()
        self.assertEqual((self.result.gone, self.result.failed), (1, 0))

    def test_아무것도_못_읽은_회차의_404는_세지_않는다(self):
        self.failures = {_url(1): DetailUnavailableError(404)}

        self.run_rechecks(other_read=False)

        self.gone.assert_not_called()
        self.record_failure.assert_called_once_with("dsn", 10)

    def test_읽기_실패는_마감이_아니다(self):
        self.failures = {_url(1): DetailUnavailableError(500)}

        self.run_rechecks(other_read=True)

        self.record_failure.assert_called_once_with("dsn", 10)
        self.save.assert_not_called()
        self.gone.assert_not_called()
        self.assertEqual(self.result.failures, {"DetailUnavailableError": 1})

    def test_차단되면_읽던_공고를_뒤로_미루고_멈춘다(self):
        self.collect.side_effect = CollectBlockedError("403")

        with self.assertRaises(CollectBlockedError):
            self.run_rechecks()

        self.record_failure.assert_called_once_with("dsn", 10)

    def test_차단_기록까지_실패해도_차단을_알리고_실패_종류를_남긴다(self):
        self.collect.side_effect = CollectBlockedError("403")
        self.record_failure.side_effect = psycopg.OperationalError("secret dsn")

        with self.assertRaises(CollectBlockedError):
            self.run_rechecks()

        self.assertEqual(self.result.error_type, "OperationalError")

    def test_대상이_없으면_원티드를_열지_않는다(self):
        self.fetch.return_value = []

        self.run_rechecks()

        self.collect.assert_not_called()


if __name__ == "__main__":
    unittest.main()
