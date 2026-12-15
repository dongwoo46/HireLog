# tests/crawl_tests/test_main.py

import unittest
from unittest import mock

from crawl import main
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
            collect.assert_called_once_with(max_scrolls=3)
            dsn, candidates = insert.call_args.args
            self.assertEqual(dsn, "postgresql://u:p@localhost/db")
            self.assertEqual(candidates[0].url, "https://www.wanted.co.kr/wd/1")


if __name__ == "__main__":
    unittest.main()
