# tests/crawl_tests/test_fsc_lookup.py

import unittest
from datetime import date
from unittest import mock

from crawl.fsc_lookup import lookup_corporation
from crawl.gov_repository import GovTarget

TODAY = date(2026, 12, 27)
NPS = {"match": {"business_no": "111111"}}


def corporation(name="(주)가나", corp_no="C1", bzno="1111112345", until="20261225"):
    return {"corpNm": name, "crno": corp_no, "bzno": bzno, "lastOpegDt": until}


def finance(year="2024", kind="120", sales="1", base="20241231"):
    return {"bizYear": year, "fnclDcd": kind, "enpSaleAmt": sales, "basDt": base}


def _sure(value):
    if value is None:
        raise AssertionError("값이 있어야 함")
    return value


class LookupCorporationTest(unittest.TestCase):
    def setUp(self):
        self.client = mock.Mock()
        self.client.read_finances.return_value = [finance()]

    def lookup(self, rows, name="가나", stored=None):
        self.client.find_by_name.side_effect = lambda searched: (
            rows(searched) if callable(rows) else rows
        )
        payloads = {"NPS": NPS} if stored is None else {"NPS": NPS, "FSC": stored}
        return lookup_corporation(self.client, GovTarget(1, name, payloads), TODAY)

    def test_이름과_사업자번호_앞자리가_같은_법인의_재무를_저장한다(self):
        found = self.lookup(
            [corporation(), corporation(corp_no="C2", bzno="2222221234")]
        )

        self.client.read_finances.assert_called_once_with("C1")
        self.assertEqual(
            found.payload, {"corporation": corporation(), "finances": [finance()]}
        )

    def test_같은_법인이_기간마다_여러_줄이면_가장_나중까지_공개된_줄을_쓴다(self):
        old = corporation(name="가나", until="20250101")

        found = self.lookup([old, corporation(), old])

        self.assertEqual(_sure(found.payload)["corporation"], corporation())

    def test_확실하지_않으면_이유만_남긴다(self):
        cases = (
            ("NAME_NOT_FOUND", []),
            ("NAME_NOT_FOUND", [corporation(name="가나다")]),
            ("NO_EVIDENCE", [corporation(bzno="2222221234")]),
            ("NO_EVIDENCE", [corporation(bzno=None)]),
            ("NO_EVIDENCE", [corporation(corp_no="")]),
            ("SEVERAL_MATCHED", [corporation(), corporation(corp_no="C2")]),
            ("TOO_MANY_CORPORATIONS", None),
        )
        for reason, rows in cases:
            with self.subTest(reason, rows=rows):
                found = self.lookup(rows)
                self.assertEqual((found.payload, found.reason), (None, reason))
        self.client.read_finances.assert_not_called()

    def test_괄호_앞_이름으로_없으면_괄호_안_이름으로_찾는다(self):
        found = self.lookup(
            lambda name: [corporation()] if name == "가나" else [], name="라마(가나)"
        )

        self.assertIsNotNone(found.payload)

    def test_재무가_없는_법인도_기본정보를_저장한다(self):
        self.client.read_finances.return_value = []

        self.assertEqual(_sure(self.lookup([corporation()]).payload)["finances"], [])

    def test_재무는_최근_연도부터_두고_연결과_별도를_따로_남긴다(self):
        self.client.read_finances.return_value = [
            finance("2023", base="20231231"),
            finance("2024", "110"),
            finance("2024", "120"),
        ]

        finances = _sure(self.lookup([corporation()]).payload)["finances"]

        self.assertEqual(
            [(row["bizYear"], row["fnclDcd"]) for row in finances],
            [("2024", "120"), ("2024", "110"), ("2023", "120")],
        )

    def test_다시_읽을_때는_법인번호로_찾고_옛_연도를_남긴다(self):
        stored = {
            "corporation": corporation(until="20250101"),
            "finances": [finance("2024", sales="1"), finance("2015", base="20151231")],
        }
        renamed = corporation(name="새이름")
        self.client.find_by_number.return_value = [renamed]
        self.client.read_finances.return_value = [finance("2024", sales="2")]

        found = self.lookup([], stored=stored)

        self.client.find_by_name.assert_not_called()
        self.assertEqual(_sure(found.payload)["corporation"], renamed)
        self.assertEqual(
            [
                (row["bizYear"], row["enpSaleAmt"])
                for row in _sure(found.payload)["finances"]
            ],
            [("2024", "2"), ("2015", "1")],
        )
        self.assertFalse(found.unchanged)

    def test_다시_읽을_때_자료에서_사라졌으면_앞서_모은_값을_남긴다(self):
        stored = {"corporation": corporation(), "finances": [finance()]}
        self.client.find_by_number.return_value = []
        self.client.read_finances.return_value = []

        found = self.lookup([], stored=stored)

        self.assertEqual((found.payload, found.unchanged), (stored, True))


if __name__ == "__main__":
    unittest.main()
