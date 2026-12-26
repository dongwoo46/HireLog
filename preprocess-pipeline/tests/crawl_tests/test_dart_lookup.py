# tests/crawl_tests/test_dart_lookup.py

import unittest
from datetime import date
from unittest import mock

from crawl.dart_lookup import lookup_disclosure
from crawl.gov_client import GovApiError
from crawl.gov_repository import GovTarget

TODAY = date(2026, 12, 27)
CORPORATION = {"fssCorpUnqNo": "D1", "crno": "C1", "bzno": "B1"}
COMPANY = {"corp_code": "D1", "jurir_no": "C1", "bizr_no": "B1"}


def report(year):
    return {"finances": [{"매출": year}], "employees": [{"직원": year}]}


def _sure(value):
    if value is None:
        raise AssertionError("값이 있어야 함")
    return value


class LookupDisclosureTest(unittest.TestCase):
    def setUp(self):
        self.client = mock.Mock()
        self.client.read_company.return_value = COMPANY
        self.publish(2025, 2024, 2023)

    def publish(self, *years):
        def read(kind):
            return lambda _code, year: report(year)[kind] if year in years else []

        self.client.read_finances.side_effect = read("finances")
        self.client.read_employees.side_effect = read("employees")

    def lookup(self, corporation=None, stored=None):
        payloads = {"FSC": {"corporation": corporation or CORPORATION}}
        if stored is not None:
            payloads["DART"] = stored
        return lookup_disclosure(self.client, GovTarget(1, "가나", payloads), TODAY)

    def test_최근_재무와_해마다_직원을_저장한다(self):
        self.publish(2025, 2024, 2023, 2022)

        found = self.lookup()

        # 재무는 한 보고서에 3년치가 들어 있어 최근 것만 읽음
        self.assertEqual(
            found.payload,
            {
                "company": COMPANY,
                "reports": {
                    "2025": report(2025),
                    "2024": {"finances": [], "employees": report(2024)["employees"]},
                    "2023": {"finances": [], "employees": report(2023)["employees"]},
                },
            },
        )
        self.assertFalse(found.unchanged)

    def test_최근_해에_재무만_없으면_앞_해의_재무를_읽는다(self):
        self.client.read_finances.side_effect = lambda _code, year: (
            report(2024)["finances"] if year == 2024 else []
        )

        reports = _sure(self.lookup().payload)["reports"]

        self.assertEqual(reports["2025"]["finances"], [])
        self.assertEqual(reports["2024"], report(2024))

    def test_최근_3년_보고서가_없으면_정상적인_없음이다(self):
        self.publish(2022)

        found = self.lookup()

        self.assertEqual((found.payload, found.reason), (None, "NO_REPORT"))

    def test_DART_번호가_없으면_부르지_않는다(self):
        for number in ("", None):
            with self.subTest(number):
                found = self.lookup({**CORPORATION, "fssCorpUnqNo": number})
                self.assertEqual(found.reason, "NO_DART_NUMBER")
        self.client.read_company.assert_not_called()

    def test_법인번호가_다르면_다른_회사로_본다(self):
        for numbers in (
            {"jurir_no": "C2"},
            {"jurir_no": "", "bizr_no": "B2"},
            {"jurir_no": "", "bizr_no": ""},
        ):
            with self.subTest(numbers):
                self.client.read_company.return_value = {**COMPANY, **numbers}
                self.assertEqual(self.lookup().reason, "NO_EVIDENCE")
        self.client.read_company.return_value = {}
        self.assertEqual(self.lookup().reason, "NO_EVIDENCE")
        self.client.read_finances.assert_not_called()

    def test_법인번호가_비면_사업자번호로_확인한다(self):
        self.client.read_company.return_value = {**COMPANY, "jurir_no": ""}

        self.assertIsNotNone(self.lookup().payload)

    def test_다시_읽으면_새_해를_더하고_옛_해와_빠진_값을_남긴다(self):
        stored = {
            "company": COMPANY,
            "reports": {"2024": report(2024), "2021": report(2021)},
        }
        self.publish(2025)

        found = self.lookup(stored=stored)

        self.assertTrue(found.unchanged)
        self.assertEqual(
            _sure(found.payload)["reports"],
            {
                "2025": report(2025),
                "2024": report(2024),
                "2021": report(2021),
            },
        )

    def test_다시_읽을_때_보고서가_안_나와도_모은_값을_지우지_않는다(self):
        stored = {"company": COMPANY, "reports": {"2024": report(2024)}}
        self.publish()

        found = self.lookup(stored=stored)

        self.assertEqual((found.payload, found.unchanged), (stored, True))

    def test_확인한_회사의_번호가_달라지면_실패로_남긴다(self):
        self.client.read_company.return_value = {**COMPANY, "jurir_no": "C2"}

        with self.assertRaises(GovApiError):
            self.lookup(stored={"company": COMPANY, "reports": {}})


if __name__ == "__main__":
    unittest.main()
