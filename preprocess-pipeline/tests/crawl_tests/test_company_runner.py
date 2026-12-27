# tests/crawl_tests/test_company_runner.py

import unittest
from unittest import mock

import psycopg

from crawl import company_runner
from crawl.company_repository import CompanyTarget
from crawl.company_runner import CompanyResult
from crawl.react_stream import DetailParseError
from crawl.wanted_collector import CollectBlockedError, DetailUnavailableError
from crawl.wanted_company_parser import WantedCompany

URL = "https://www.wanted.co.kr/company/7"
OTHER_URL = "https://www.wanted.co.kr/company/8"
TARGETS = [CompanyTarget("7", "가"), CompanyTarget("8", "나")]
PAYLOAD = {"info": {"name": "가"}, "summary": None}


class CompanyRunnerTest(unittest.TestCase):
    def setUp(self):
        self.save = self._patch("save_company")
        self.fail_company = self._patch("record_company_failure", return_value=1)
        self.give_up = self._patch("give_up_gone_companies")
        self.targets = self._patch("fetch_company_targets", return_value=TARGETS)
        self.sleep = self._patch("time").sleep
        self.collect = self._patch(
            "collect_companies",
            side_effect=lambda urls, on_html, _: [on_html(url, "html") for url in urls],
        )
        self.parse = self._patch(
            "parse_wanted_company", return_value=WantedCompany("가", PAYLOAD, ())
        )

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(company_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def run_companies(self):
        result = CompanyResult()
        company_runner.run_companies("dsn", 10, result)
        return result

    def test_읽을_회사가_없으면_원티드를_열지_않는다(self):
        self.targets.return_value = []

        self.run_companies()

        self.collect.assert_not_called()
        self.sleep.assert_not_called()

    def test_공고를_읽은_뒤_쉬고_회사를_저장한다(self):
        result = self.run_companies()

        self.sleep.assert_called_once_with(15)
        self.assertEqual(self.collect.call_args.args[0], [URL, OTHER_URL])
        self.save.assert_any_call("dsn", TARGETS[0], PAYLOAD)
        self.assertEqual(result.saved, 2)

    def test_이름을_모르는_등록_회사는_페이지의_이름으로_저장한다(self):
        self.targets.return_value = [CompanyTarget("7", "")]

        self.run_companies()

        self.save.assert_called_once_with("dsn", CompanyTarget("7", "가"), PAYLOAD)

    def test_한_회사가_실패해도_다음_회사를_저장한다(self):
        for error in (DetailParseError("broken"), psycopg.DataError("bad")):
            with self.subTest(type(error).__name__):
                self.save.reset_mock()
                self.parse.side_effect = [error, WantedCompany("나", PAYLOAD, ())]
                with self.assertLogs("crawl.company_runner", level="WARNING"):
                    result = self.run_companies()
                self.fail_company.assert_called_with(
                    "dsn", TARGETS[0], mock.ANY, gone=False
                )
                self.save.assert_called_once_with("dsn", TARGETS[1], PAYLOAD)
                self.assertEqual((result.saved, result.failed), (1, 1))

    def test_다른_회사가_읽힌_회차에서만_사라진_회사를_포기한다(self):
        for reads_other in (True, False):

            def visit(_, on_html, on_failure, reads_other=reads_other):
                on_failure(URL, DetailUnavailableError(404))
                if reads_other:
                    on_html(OTHER_URL, "html")

            with self.subTest(reads_other=reads_other):
                self.give_up.reset_mock()
                self.collect.side_effect = visit
                with self.assertLogs("crawl.company_runner", level="WARNING"):
                    result = self.run_companies()
                self.assertEqual((result.gone, result.failed), (1, 0))
                self.assertEqual(self.give_up.called, reads_other)

    def test_차단되면_읽던_회사를_뒤로_미루고_그대로_올린다(self):
        def visit(_, on_html, __):
            on_html(URL, "html")
            raise CollectBlockedError("403")

        self.collect.side_effect = visit

        with self.assertRaises(CollectBlockedError):
            self.run_companies()

        self.fail_company.assert_called_once_with(
            "dsn", TARGETS[1], "CollectBlockedError: 403", gone=False
        )

    def test_차단을_기록하지_못해도_차단을_올린다(self):
        self.collect.side_effect = CollectBlockedError("403")
        self.fail_company.side_effect = psycopg.OperationalError("s3cret")

        with self.assertLogs("crawl.company_runner", level="ERROR") as logs:
            with self.assertRaises(CollectBlockedError):
                self.run_companies()

        self.assertNotIn("s3cret", "".join(logs.output))

    def test_세_번_넘게_실패한_회사는_따로_센다(self):
        for attempts, expected in ((3, (1, 0)), (4, (0, 1))):
            with self.subTest(attempts=attempts):
                self.targets.return_value = TARGETS[:1]
                self.fail_company.return_value = attempts
                self.parse.side_effect = DetailParseError("broken")
                with self.assertLogs("crawl.company_runner", level="WARNING"):
                    result = self.run_companies()
                self.assertEqual((result.failed, result.failed_again), expected)

    def test_DB_연결이_끊기면_회사_실패로_삼키지_않는다(self):
        self.save.side_effect = psycopg.OperationalError("down")

        with self.assertRaises(psycopg.OperationalError):
            self.run_companies()

    def test_사라진_항목을_회사_수로_센다(self):
        self.parse.return_value = WantedCompany("가", PAYLOAD, ("sales",))

        self.assertEqual(self.run_companies().missing_keys, {"sales": 2})
