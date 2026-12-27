# tests/crawl_tests/test_detail_runner.py

import unittest
from unittest import mock

import psycopg

from crawl import detail_runner
from crawl.detail_runner import DetailResult
from crawl.wanted_collector import DetailUnavailableError
from crawl.wanted_detail_parser import DetailParseError, WantedDetail
from crawl.wanted_filter import FilterReason

URL = "https://www.wanted.co.kr/wd/7"


def _detail(added=()):
    return WantedDetail(URL, {"id": 7}, ("Kafka",), ("스톡옵션",), added, ())


class DetailRunnerTest(unittest.TestCase):
    def setUp(self):
        self.repo = {
            name: self._patch(name)
            for name in (
                "save_detail",
                "exclude_candidate",
                "record_detail_failure",
                "give_up_gone",
            )
        }
        self._patch("fetch_detail_targets", return_value=[URL])
        self._patch("fetch_excluded_companies", return_value={"5"})
        self._patch(
            "collect_details",
            side_effect=lambda urls, on_html, _: [on_html(url, "html") for url in urls],
        )
        self.parse = self._patch("parse_wanted_detail", return_value=_detail())
        self.filter = self._patch("first_filter", return_value=None)

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(detail_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def run_details(self, listed=()):
        result = DetailResult()
        listed_urls = None if listed is None else set(listed)
        detail_runner.run_details("dsn", 10, listed_urls, result)
        return result

    def test_내려간_공고는_실패로_세지_않는다(self):
        for status, expected in ((404, (1, 0)), (500, (0, 1))):
            with self.subTest(status=status):
                self._patch(
                    "collect_details",
                    side_effect=lambda urls, _, on_failure: on_failure(
                        URL, DetailUnavailableError(status)
                    ),
                )
                with self.assertLogs("crawl.detail_runner", level="WARNING"):
                    result = self.run_details()
                self.assertEqual((result.gone, result.failed), expected)
                self.repo["record_detail_failure"].assert_called_with(
                    "dsn", URL, mock.ANY, gone=status == 404
                )
                # 다른 공고가 읽히지 않은 회차의 404 로는 포기하지 않음
                self.repo["give_up_gone"].assert_not_called()

    def test_다른_공고가_읽힌_회차에서만_내려간_공고를_포기한다(self):
        def visit(urls, on_html, on_failure):
            on_html(URL, "html")
            on_failure("gone", DetailUnavailableError(404))

        self._patch("collect_details", side_effect=visit)
        for listed, gives_up in (((), True), (("gone",), False)):
            with self.subTest(listed=listed):
                self.repo["give_up_gone"].reset_mock()
                with self.assertLogs("crawl.detail_runner", level="WARNING"):
                    result = self.run_details(listed)
                self.assertEqual(result.gone_suspicious, not gives_up)
                self.assertEqual(self.repo["give_up_gone"].called, gives_up)

    def test_목록을_안_읽은_회차에서는_내려간_공고를_포기하지_않는다(self):
        def visit(urls, on_html, on_failure):
            on_html(URL, "html")
            on_failure("gone", DetailUnavailableError(404))

        self._patch("collect_details", side_effect=visit)
        with self.assertLogs("crawl.detail_runner", level="WARNING"):
            result = self.run_details(listed=None)

        self.assertEqual((result.gone, result.gone_listed), (1, 0))
        self.repo["give_up_gone"].assert_not_called()

    def test_비어_있는_항목과_바뀐_항목을_센다(self):
        self.parse.return_value = _detail(added=("new_field",))

        with self.assertLogs("crawl.detail_runner", level="WARNING"):
            result = self.run_details()

        self.assertEqual((result.without_career, result.without_location), (1, 1))
        self.assertEqual(result.without_skill_tags, 0)
        self.assertEqual(result.metrics()["added_keys"], ["new_field"])

    def test_통과한_공고는_원본과_태그를_저장한다(self):
        result = self.run_details()

        self.repo["save_detail"].assert_called_once_with(
            "dsn",
            URL,
            {
                "payload": {"id": 7},
                "skill_tags": ["Kafka"],
                "company_tags": ["스톡옵션"],
                "tech_stack": [{"name": "kafka", "sections": ["skill_tags"]}],
            },
        )
        self.parse.assert_called_once_with("html", 7)
        self.assertEqual(result.saved, 1)

    def test_제외한_공고는_이유만_남기고_본문을_저장하지_않는다(self):
        self.filter.return_value = FilterReason.LOCATION

        result = self.run_details()

        self.repo["exclude_candidate"].assert_called_once_with("dsn", URL, "LOCATION")
        self.repo["save_detail"].assert_not_called()
        self.assertFalse(result.all_failed)

    def test_관리자가_제외한_회사의_새_공고는_저장하지_않는다(self):
        for company_id, reason in ((5, "EXCLUDED_COMPANY"), (6, None)):
            with self.subTest(company_id=company_id):
                self.repo["exclude_candidate"].reset_mock()
                payload = {"id": 7, "company": {"company_id": company_id}}
                self.parse.return_value = WantedDetail(URL, payload, (), (), (), ())

                result = self.run_details()

                self.assertEqual(result.excluded, int(reason is not None))
                if reason:
                    self.repo["exclude_candidate"].assert_called_once_with(
                        "dsn", URL, reason
                    )
                else:
                    self.repo["exclude_candidate"].assert_not_called()

    def test_데이터를_못_꺼내면_실패를_기록한다(self):
        self.parse.side_effect = DetailParseError("broken")

        with self.assertLogs("crawl.detail_runner", level="WARNING"):
            result = self.run_details()

        self.repo["record_detail_failure"].assert_called_once_with(
            "dsn", URL, "DetailParseError: broken", gone=False
        )
        self.assertTrue(result.all_failed)

    def test_예상과_다른_모양의_값은_그_공고만_실패로_기록한다(self):
        for error in (
            AttributeError("no get"),
            UnicodeDecodeError("utf-8", b"x", 0, 1, "bad"),
        ):
            with self.subTest(type(error).__name__):
                self.repo["record_detail_failure"].reset_mock()
                self.parse.side_effect = error
                with self.assertLogs("crawl.detail_runner", level="WARNING"):
                    result = self.run_details()
                self.repo["record_detail_failure"].assert_called_once()
                self.assertEqual((result.saved, result.failed), (0, 1))

    def test_DB가_거부하는_값이_든_공고는_실패로_기록하고_넘어간다(self):
        # JSONB 는 NUL 문자를 거부함. 예외가 새면 그 공고가 매 회차 뒤의 공고를 모두 막음
        self.repo["save_detail"].side_effect = psycopg.DataError("bad escape")

        with self.assertLogs("crawl.detail_runner", level="WARNING"):
            result = self.run_details()

        self.repo["record_detail_failure"].assert_called_once()
        self.assertEqual((result.saved, result.failed), (0, 1))

    def test_DB_연결이_끊기면_공고_실패로_세지_않고_중단한다(self):
        self.repo["save_detail"].side_effect = psycopg.OperationalError("down")

        with self.assertRaises(psycopg.OperationalError):
            self.run_details()

        self.repo["record_detail_failure"].assert_not_called()

    def test_원티드_항목이_바뀌면_경고하고_저장은_한다(self):
        self.parse.return_value = _detail(added=("new_field",))

        with self.assertLogs("crawl.detail_runner", level="WARNING") as logs:
            self.run_details()

        self.assertIn("SCHEMA_CHANGED", logs.output[0])
        self.repo["save_detail"].assert_called_once()


if __name__ == "__main__":
    unittest.main()
