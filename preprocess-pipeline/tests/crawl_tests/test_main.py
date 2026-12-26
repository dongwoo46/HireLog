# tests/crawl_tests/test_main.py

import unittest
from unittest import mock

import psycopg
from playwright.sync_api import Error as PlaywrightError

from crawl import main
from crawl.list_pages import ListEnd
from crawl.run_report import RunStatus
from crawl.run_repository import StartedRun
from crawl.wanted_collector import CollectBlockedError, CollectNoCardsError, ListPage

_CARD = (
    '<a href="/wd/1">'
    '<span class="JobCard_JobCard__body__position__a1">백엔드</span>'
    '<span class="CompanyNameWithLocationPeriod_CompanyNameWithLocationPeriod__company__b2">회사</span>'
    "</a>"
)
_PAGE = ListPage(_CARD, ListEnd.CAUGHT_UP)


def _env(**overrides):
    base = {"CRAWL_DB_DSN": "postgresql://u:p@localhost/db"}
    base.update(overrides)
    return mock.patch.dict("os.environ", base, clear=True)


class MainExitCodeTest(unittest.TestCase):
    def setUp(self):
        self.fetch_known = self._patch("fetch_known_urls", return_value=set())
        self.initialized = self._patch(
            "fetch_initialized_lists", return_value=set(main.LIST_URLS)
        )
        self.history = self._patch("fetch_history", return_value=[])
        self.details = self._patch("run_details")
        self.companies = self._patch("run_companies")
        self.rechecks = self._patch("run_rechecks")
        self.start = self._patch("start_run", return_value=StartedRun(7, False, 50))
        self.finish = self._patch("finish_run")
        self.sleep = self._patch("time").sleep

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(main, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def test_DB를_못_읽으면_원티드를_열지_않고_1로_끝난다(self):
        self.fetch_known.side_effect = RuntimeError("db down")
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html") as collect,
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)
            collect.assert_not_called()
            insert.assert_not_called()

    def test_DB_오류가_나도_비밀번호를_로그에_남기지_않는다(self):
        secret = "s3cr%zzet"
        self.fetch_known.side_effect = ValueError(
            f"invalid percent-encoded token: {secret}"
        )
        with _env(), self.assertLogs("crawl.main", level="ERROR") as logs:
            self.assertEqual(main.run(), main.EXIT_FAILED)

        output = "\n".join(logs.output) + "".join(
            str(record.exc_info) for record in logs.records
        )
        self.assertNotIn(secret, output)
        self.assertTrue(all(record.exc_info is None for record in logs.records))

    def test_저장_오류가_나도_비밀번호를_로그에_남기지_않는다(self):
        secret = "s3cr%zzet"
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(
                main,
                "insert_candidates",
                side_effect=ValueError(f"bad dsn {secret}"),
            ),
            self.assertLogs("crawl.main", level="ERROR") as logs,
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)

        output = "\n".join(logs.output) + "".join(
            str(record.exc_info) for record in logs.records
        )
        self.assertNotIn(secret, output)

    def test_재확인이_실패해도_회차는_성공이고_종류만_남긴다(self):
        self.rechecks.side_effect = psycopg.OperationalError("secret dsn")
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
            self.assertLogs("crawl.main", level="ERROR") as logs,
        ):
            self.assertEqual(main.run(), main.EXIT_OK)

        metrics = self.finish.call_args.args[3]
        self.assertEqual(metrics["rechecks"]["error_type"], "OperationalError")
        self.assertNotIn("secret dsn", "\n".join(logs.output))

    def test_재확인에서_차단되면_회차를_멈춘다(self):
        self.rechecks.side_effect = CollectBlockedError("403")
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
        ):
            self.assertEqual(main.run(), main.EXIT_BLOCKED)

    def test_목록과_목록_사이에_쉰다(self):
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
        ):
            main.run()

        self.assertEqual(
            self.sleep.call_args_list,
            [mock.call(main.LIST_INTERVAL_SECONDS)] * (len(main.LIST_URLS) - 1),
        )

    def test_이미_본_URL은_원티드_후보만_조회한다(self):
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
        ):
            main.run()

        self.fetch_known.assert_called_once_with(
            "postgresql://u:p@localhost/db", "WANTED"
        )

    def test_이미_본_URL을_수집기에_넘긴다(self):
        self.fetch_known.return_value = {"https://www.wanted.co.kr/wd/9"}
        with (
            _env(),
            mock.patch.object(
                main, "collect_wanted_list_html", return_value=_PAGE
            ) as collect,
            mock.patch.object(main, "insert_candidates"),
        ):
            main.run()
            self.assertEqual(
                collect.call_args.kwargs["known_urls"],
                {"https://www.wanted.co.kr/wd/9"},
            )

    def test_DSN이_없으면_수집하지_않고_2로_끝난다(self):
        with (
            _env(CRAWL_DB_DSN=""),
            mock.patch.object(main, "collect_wanted_list_html") as collect,
        ):
            self.assertEqual(main.run(), main.EXIT_CONFIG)
            collect.assert_not_called()

    def test_스크롤_횟수가_범위를_벗어나면_2로_끝난다(self):
        for bad in ("abc", "0", "21", "-1", ""):
            with (
                self.subTest(value=bad),
                _env(CRAWL_MAX_SCROLLS=bad),
                mock.patch.object(main, "collect_wanted_list_html") as collect,
            ):
                self.assertEqual(main.run(), main.EXIT_CONFIG)
                collect.assert_not_called()

    def test_차단되면_저장하지_않고_3으로_끝난다(self):
        with (
            _env(),
            mock.patch.object(
                main, "collect_wanted_list_html", side_effect=CollectBlockedError("403")
            ),
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_BLOCKED)
            insert.assert_not_called()

    def test_카드가_안_뜨면_저장하지_않고_1로_끝난다(self):
        with (
            _env(),
            mock.patch.object(
                main,
                "collect_wanted_list_html",
                side_effect=CollectNoCardsError("none"),
            ),
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)
            insert.assert_not_called()

    def test_파싱된_후보가_0건이면_저장하지_않고_1로_끝난다(self):
        with (
            _env(),
            mock.patch.object(
                main,
                "collect_wanted_list_html",
                return_value=ListPage("<html></html>", ListEnd.LAST_PAGE),
            ),
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)
            insert.assert_not_called()

    def test_성공하면_후보를_저장하고_0으로_끝난다(self):
        with (
            _env(CRAWL_MAX_SCROLLS="3"),
            mock.patch.object(
                main, "collect_wanted_list_html", return_value=_PAGE
            ) as collect,
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_OK)
            self.assertEqual(
                [call.kwargs for call in collect.call_args_list],
                [
                    {"list_url": url, "max_scrolls": 3, "known_urls": set()}
                    for url in main.LIST_URLS.values()
                ],
            )
            self.assertEqual(
                [call.args[2:] for call in insert.call_args_list],
                [(name, False) for name in main.LIST_URLS],
            )
            dsn, candidates = insert.call_args.args[:2]
            self.assertEqual(dsn, "postgresql://u:p@localhost/db")
            self.assertEqual(candidates[0].url, "https://www.wanted.co.kr/wd/1")
            self.details.assert_called_once_with(
                dsn,
                40,
                {"https://www.wanted.co.kr/wd/1"},
                mock.ANY,
            )

    def test_본문만_읽는_회차는_목록을_열지_않는다(self):
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html") as collect,
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(read_lists=False), main.EXIT_OK)

        collect.assert_not_called()
        insert.assert_not_called()
        self.details.assert_called_once_with(
            "postgresql://u:p@localhost/db", 40, None, mock.ANY
        )

    def test_처음_보는_목록은_기준선으로_저장하고_아는_공고에서_멈추지_않는다(self):
        self.fetch_known.return_value = {"https://www.wanted.co.kr/wd/9"}
        self.initialized.return_value = {"development:0-5"}
        with (
            _env(),
            mock.patch.object(
                main, "collect_wanted_list_html", return_value=_PAGE
            ) as collect,
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            main.run()

        self.assertEqual(
            [call.args[3] for call in insert.call_args_list],
            [False, True, True, True, True],
        )
        self.assertEqual(
            [bool(call.kwargs["known_urls"]) for call in collect.call_args_list],
            [True, False, False, False, False],
        )

    def test_한_목록이_비어도_나머지와_상세는_수집하고_1로_끝난다(self):
        rest = [_PAGE] * (len(main.LIST_URLS) - 1)
        with (
            _env(),
            mock.patch.object(
                main,
                "collect_wanted_list_html",
                side_effect=[CollectNoCardsError("none"), *rest],
            ),
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)

        self.assertEqual(insert.call_count, len(rest))
        self.details.assert_called_once()

    def test_한_목록을_못_열어도_나머지와_상세는_수집하고_빈_구간을_남긴다(self):
        rest = [_PAGE] * (len(main.LIST_URLS) - 1)
        with (
            _env(),
            mock.patch.object(
                main,
                "collect_wanted_list_html",
                side_effect=[PlaywrightError("net::ERR_ABORTED"), *rest],
            ),
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)

        self.assertEqual(insert.call_count, len(rest))
        self.details.assert_called_once()
        self.assertEqual(self._recorded(), (RunStatus.FAILED, ["LIST_INCOMPLETE"]))
        self.assertEqual(self.recorded_lists()["development:0-5"]["unread_after"], 50)
        # 못 연 목록이 있으면 «빈 목록 없음» 으로 판정하지 않음
        healthy = self.finish.call_args.args[4].healthy
        self.assertNotIn("LIST_EMPTY", healthy)
        self.assertNotIn("CARD_UNREADABLE", healthy)

    def test_상세가_모두_실패하면_1로_차단되면_3으로_끝난다(self):
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
        ):
            self.details.side_effect = lambda _dsn, _limit, _listed, result: setattr(
                result, "failed", 2
            )
            self.assertEqual(main.run(), main.EXIT_FAILED)
            self.details.side_effect = CollectBlockedError("429")
            self.assertEqual(main.run(), main.EXIT_BLOCKED)

    def test_공고를_다_읽은_뒤_회사를_최대_10곳_읽는다(self):
        order = mock.Mock()
        order.attach_mock(self.details, "details")
        order.attach_mock(self.companies, "companies")
        with _env():
            self.assertEqual(main.run(read_lists=False), main.EXIT_OK)

        self.assertEqual(
            [call[0] for call in order.mock_calls], ["details", "companies"]
        )
        self.assertEqual(self.companies.call_args.args[1], 10)

    def test_회사를_읽다_차단되면_3으로_끝난다(self):
        self.companies.side_effect = CollectBlockedError("429")
        with _env():
            self.assertEqual(main.run(read_lists=False), main.EXIT_BLOCKED)

    def test_회사를_읽다_오류가_나도_공고_수집은_성공으로_남긴다(self):
        self.companies.side_effect = RuntimeError("postgresql://u:s3cret@db")
        with _env(), self.assertLogs("crawl.main", level="ERROR") as logs:
            self.assertEqual(main.run(read_lists=False), main.EXIT_OK)

        self.assertEqual(self._recorded(), (RunStatus.SUCCEEDED, ["COMPANY_FAILED"]))
        self.assertNotIn("s3cret", "".join(logs.output) + str(self.finish.call_args))

    def _recorded(self):
        self.finish.assert_called_once()
        _, run_id, status, _, judgement = self.finish.call_args.args
        self.assertEqual(run_id, 7)
        return status, [incident.type for incident in judgement.found]

    def collect(self, end):
        with (
            _env(),
            mock.patch.object(
                main, "collect_wanted_list_html", return_value=ListPage(_CARD, end)
            ) as collect,
            mock.patch.object(main, "insert_candidates") as insert,
        ):
            exit_code = main.run()
        return exit_code, collect, insert

    def recorded_lists(self):
        return self.finish.call_args.args[3]["lists"]

    def test_덜_읽은_목록은_시작_번호를_남기고_1로_끝난다(self):
        for end in (ListEnd.STALLED, ListEnd.SCROLL_CAP):
            with self.subTest(end=end):
                self.finish.reset_mock()
                exit_code, _, insert = self.collect(end)

                self.assertEqual(exit_code, main.EXIT_FAILED)
                self.assertEqual(insert.call_count, len(main.LIST_URLS))
                self.assertEqual(
                    self._recorded(), (RunStatus.FAILED, ["LIST_INCOMPLETE"])
                )
                self.assertEqual(
                    self.recorded_lists()["development:0-5"]["unread_after"], 50
                )

    def test_덜_읽은_목록만_그_전_공고까지_깊이_읽는다(self):
        self.history.return_value = [
            {"lists": {"development:0-5": {"unread_after": 9}}}
        ]
        until = self._patch("fetch_known_urls_until", return_value={"old"})

        _, collect, _ = self.collect(ListEnd.CAUGHT_UP)

        until.assert_called_once_with(mock.ANY, "WANTED", 9)
        first, second = [call.kwargs for call in collect.call_args_list[:2]]
        self.assertEqual(
            (first["known_urls"], first["max_scrolls"]),
            ({"old"}, main.RECOVERY_MAX_SCROLLS),
        )
        self.assertEqual(second["max_scrolls"], main.DEFAULT_MAX_SCROLLS)
        self.assertNotIn("unread_after", self.recorded_lists()["development:0-5"])

    def test_빈_목록과_저장_실패는_빈_구간을_채운_것으로_남기지_않는다(self):
        self.history.return_value = [
            {"lists": {name: {"unread_after": 9} for name in main.LIST_URLS}}
        ]
        self._patch("fetch_known_urls_until", return_value=set())
        with (
            _env(),
            mock.patch.object(
                main,
                "collect_wanted_list_html",
                return_value=ListPage("<html></html>", ListEnd.LAST_PAGE),
            ),
        ):
            main.run()
        self.assertEqual(self.recorded_lists()["development:0-5"]["unread_after"], 9)

        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(
                main, "insert_candidates", side_effect=RuntimeError("db down")
            ),
        ):
            main.run()
        self.assertEqual(self.recorded_lists(), {})

    def test_기준선은_상한에_닿으면_저장하고_덜_읽히면_저장하지_않는다(self):
        self.initialized.return_value = set()

        exit_code, _, insert = self.collect(ListEnd.SCROLL_CAP)
        self.assertEqual(
            (exit_code, insert.call_count), (main.EXIT_OK, len(main.LIST_URLS))
        )

        exit_code, _, insert = self.collect(ListEnd.STALLED)
        self.assertEqual((exit_code, insert.call_count), (main.EXIT_FAILED, 0))

    def test_정상_수집을_기록한다(self):
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
        ):
            main.run()

        self.assertEqual(self._recorded(), (RunStatus.SUCCEEDED, []))

    def test_빈_목록과_차단과_오류를_장애로_기록한다(self):
        cases = (
            (CollectNoCardsError("none"), RunStatus.FAILED, "LIST_EMPTY"),
            (CollectBlockedError("403"), RunStatus.BLOCKED, "BLOCKED"),
            (RuntimeError("secret"), RunStatus.FAILED, "RUN_ERROR"),
        )
        for error, status, incident in cases:
            with (
                self.subTest(incident=incident),
                _env(),
                mock.patch.object(main, "collect_wanted_list_html", side_effect=error),
            ):
                self.finish.reset_mock()
                main.run()
                self.assertEqual(self._recorded(), (status, [incident]))
                self.assertNotIn("secret", str(self.finish.call_args))

    def test_기록을_시작하지_못하면_원티드를_열지_않는다(self):
        self.start.side_effect = RuntimeError("db down")
        with _env(), mock.patch.object(main, "collect_wanted_list_html") as collect:
            self.assertEqual(main.run(), main.EXIT_FAILED)
            collect.assert_not_called()

    def test_결과를_기록하지_못하면_1로_끝난다(self):
        self.finish.side_effect = RuntimeError("db down")
        with (
            _env(),
            mock.patch.object(main, "collect_wanted_list_html", return_value=_PAGE),
            mock.patch.object(main, "insert_candidates"),
        ):
            self.assertEqual(main.run(), main.EXIT_FAILED)

    def test_상세_건수가_범위를_벗어나면_2로_끝난다(self):
        for bad in ("abc", "0", "301"):
            with self.subTest(value=bad), _env(CRAWL_MAX_DETAILS=bad):
                self.assertEqual(main.run(), main.EXIT_CONFIG)


if __name__ == "__main__":
    unittest.main()
