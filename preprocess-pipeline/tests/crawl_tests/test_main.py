# tests/crawl_tests/test_main.py

import unittest
from unittest import mock

from crawl import main
from crawl.run_report import RunStatus
from crawl.run_repository import StartedRun
from crawl.wanted_collector import CollectBlockedError, CollectNoCardsError

_CARD = (
    '<a href="/wd/1">'
    '<span class="JobCard_JobCard__body__position__a1">백엔드</span>'
    '<span class="CompanyNameWithLocationPeriod_CompanyNameWithLocationPeriod__company__b2">회사</span>'
    "</a>"
)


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
        self.details = self._patch("run_details")
        self.start = self._patch("start_run", return_value=StartedRun(7, False))
        self.finish = self._patch("finish_run")

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(main, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def test_DB를_못_읽으면_원티드를_열지_않고_1로_끝난다(self):
        self.fetch_known.side_effect = RuntimeError("db down")
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html"
        ) as collect, mock.patch.object(main, "insert_candidates") as insert:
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
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ), mock.patch.object(
            main,
            "insert_candidates",
            side_effect=ValueError(f"bad dsn {secret}"),
        ), self.assertLogs("crawl.main", level="ERROR") as logs:
            self.assertEqual(main.run(), main.EXIT_FAILED)

        output = "\n".join(logs.output) + "".join(
            str(record.exc_info) for record in logs.records
        )
        self.assertNotIn(secret, output)

    def test_이미_본_URL은_원티드_후보만_조회한다(self):
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ), mock.patch.object(main, "insert_candidates"):
            main.run()

        self.fetch_known.assert_called_once_with(
            "postgresql://u:p@localhost/db", "WANTED"
        )

    def test_이미_본_URL을_수집기에_넘긴다(self):
        self.fetch_known.return_value = {"https://www.wanted.co.kr/wd/9"}
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ) as collect, mock.patch.object(main, "insert_candidates"):
            main.run()
            self.assertEqual(
                collect.call_args.kwargs["known_urls"],
                {"https://www.wanted.co.kr/wd/9"},
            )

    def test_DSN이_없으면_수집하지_않고_2로_끝난다(self):
        with _env(CRAWL_DB_DSN=""), mock.patch.object(
            main, "collect_wanted_list_html"
        ) as collect:
            self.assertEqual(main.run(), main.EXIT_CONFIG)
            collect.assert_not_called()

    def test_스크롤_횟수가_범위를_벗어나면_2로_끝난다(self):
        for bad in ("abc", "0", "21", "-1", ""):
            with self.subTest(value=bad), _env(CRAWL_MAX_SCROLLS=bad), mock.patch.object(
                main, "collect_wanted_list_html"
            ) as collect:
                self.assertEqual(main.run(), main.EXIT_CONFIG)
                collect.assert_not_called()

    def test_차단되면_저장하지_않고_3으로_끝난다(self):
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", side_effect=CollectBlockedError("403")
        ), mock.patch.object(main, "insert_candidates") as insert:
            self.assertEqual(main.run(), main.EXIT_BLOCKED)
            insert.assert_not_called()

    def test_카드가_안_뜨면_저장하지_않고_1로_끝난다(self):
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", side_effect=CollectNoCardsError("none")
        ), mock.patch.object(main, "insert_candidates") as insert:
            self.assertEqual(main.run(), main.EXIT_FAILED)
            insert.assert_not_called()

    def test_파싱된_후보가_0건이면_저장하지_않고_1로_끝난다(self):
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value="<html></html>"
        ), mock.patch.object(main, "insert_candidates") as insert:
            self.assertEqual(main.run(), main.EXIT_FAILED)
            insert.assert_not_called()

    def test_성공하면_후보를_저장하고_0으로_끝난다(self):
        with _env(CRAWL_MAX_SCROLLS="3"), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ) as collect, mock.patch.object(main, "insert_candidates") as insert:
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
                dsn, main.DEFAULT_MAX_DETAILS, mock.ANY
            )

    def test_처음_보는_목록은_기준선으로_저장하고_아는_공고에서_멈추지_않는다(self):
        self.fetch_known.return_value = {"https://www.wanted.co.kr/wd/9"}
        self.initialized.return_value = {"development:0-5"}
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ) as collect, mock.patch.object(main, "insert_candidates") as insert:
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
        rest = [_CARD] * (len(main.LIST_URLS) - 1)
        with _env(), mock.patch.object(
            main,
            "collect_wanted_list_html",
            side_effect=[CollectNoCardsError("none"), *rest],
        ), mock.patch.object(main, "insert_candidates") as insert:
            self.assertEqual(main.run(), main.EXIT_FAILED)

        self.assertEqual(insert.call_count, len(rest))
        self.details.assert_called_once()

    def test_상세가_모두_실패하면_1로_차단되면_3으로_끝난다(self):
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ), mock.patch.object(main, "insert_candidates"):
            self.details.side_effect = lambda _dsn, _limit, result: setattr(
                result, "failed", 2
            )
            self.assertEqual(main.run(), main.EXIT_FAILED)
            self.details.side_effect = CollectBlockedError("429")
            self.assertEqual(main.run(), main.EXIT_BLOCKED)

    def _recorded(self):
        self.finish.assert_called_once()
        _, run_id, status, _, judgement = self.finish.call_args.args
        self.assertEqual(run_id, 7)
        return status, [incident.type for incident in judgement.found]

    def test_정상_수집을_기록한다(self):
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ), mock.patch.object(main, "insert_candidates"):
            main.run()

        self.assertEqual(self._recorded(), (RunStatus.SUCCEEDED, []))

    def test_빈_목록과_차단과_오류를_장애로_기록한다(self):
        cases = (
            (CollectNoCardsError("none"), RunStatus.FAILED, "LIST_EMPTY"),
            (CollectBlockedError("403"), RunStatus.BLOCKED, "BLOCKED"),
            (RuntimeError("secret"), RunStatus.FAILED, "RUN_ERROR"),
        )
        for error, status, incident in cases:
            with self.subTest(incident=incident), _env(), mock.patch.object(
                main, "collect_wanted_list_html", side_effect=error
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
        with _env(), mock.patch.object(
            main, "collect_wanted_list_html", return_value=_CARD
        ), mock.patch.object(main, "insert_candidates"):
            self.assertEqual(main.run(), main.EXIT_FAILED)

    def test_상세_건수가_범위를_벗어나면_2로_끝난다(self):
        for bad in ("abc", "0", "301"):
            with self.subTest(value=bad), _env(CRAWL_MAX_DETAILS=bad):
                self.assertEqual(main.run(), main.EXIT_CONFIG)


if __name__ == "__main__":
    unittest.main()
