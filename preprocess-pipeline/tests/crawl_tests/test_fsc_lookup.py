# tests/crawl_tests/test_fsc_lookup.py

import unittest
from datetime import date
from unittest import mock

from crawl.fsc_lookup import lookup_corporation
from crawl.gov_client import GovApiError
from crawl.gov_repository import GovTarget

TODAY = date(2026, 12, 27)
NPS = {"match": {"business_no": "111111"}}


def corporation(name="(주)가나", corp_no="C1", bzno="1111112345", until="20261225"):
    return {"corpNm": name, "crno": corp_no, "bzno": bzno, "lastOpegDt": until}


def finance(year="2024", kind="120", sales="1", base="20241231"):
    return {
        "bizYear": year,
        "fnclDcd": kind,
        "enpSaleAmt": sales,
        "basDt": base,
        "curCd": "KRW",
    }


def _sure(value):
    if value is None:
        raise AssertionError("값이 있어야 함")
    return value


class LookupCorporationTest(unittest.TestCase):
    def setUp(self):
        self.client = mock.Mock()
        self.client.read_finances.return_value = [finance()]
        self.client.find_by_number.return_value = []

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

    def test_이름이_바뀐_법인은_새_이름의_최신_줄을_쓴다(self):
        renamed = corporation(name="새이름", until="20261225")
        self.client.find_by_number.return_value = [renamed]

        found = self.lookup([corporation(until="20230101")])

        self.assertEqual(_sure(found.payload)["corporation"], renamed)

    def test_국민연금_번호가_비었거나_짧으면_같다고_보지_않는다(self):
        for number in ("", "1", None):
            with self.subTest(number):
                nps = {"match": {"business_no": number}}
                with mock.patch.dict(NPS, nps):
                    self.assertEqual(self.lookup([corporation()]).reason, "NO_EVIDENCE")

    def test_괄호_앞_이름에서_난_이유를_남긴다(self):
        found = self.lookup(
            lambda name: [corporation(bzno="2222221234")] if name == "가나" else None,
            name="가나(라)",
        )

        self.assertEqual(found.reason, "NO_EVIDENCE")

    def test_괄호_앞_이름으로_없으면_괄호_안_이름으로_찾는다(self):
        found = self.lookup(
            lambda name: [corporation()] if name == "가나" else [], name="라마(가나)"
        )

        self.assertIsNotNone(found.payload)

    def test_서비스_이름으로_없으면_국민연금_사업장_이름으로_찾는다(self):
        nps = {"workplace": {"name": "(주)가나(일용)"}}

        with mock.patch.dict(NPS, nps):
            found = self.lookup(
                lambda name: [corporation()] if name == "가나" else [], name="라마"
            )

        self.assertIsNotNone(found.payload)
        searched = [call.args[0] for call in self.client.find_by_name.call_args_list]
        self.assertEqual(searched, ["라마", "가나"])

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

    def test_결산월을_바꾼_해의_결산을_모두_남긴다(self):
        self.client.read_finances.return_value = [
            finance("2020", base="20200331", sales="100"),
            finance("2020", base="20201231", sales="75"),
        ]

        finances = _sure(self.lookup([corporation()]).payload)["finances"]

        self.assertEqual([row["enpSaleAmt"] for row in finances], ["75", "100"])

    def test_다시_읽은_값이_더_옛것이거나_비어_있으면_앞서_모은_값을_남긴다(self):
        stored = {"corporation": corporation(), "finances": [finance(sales="24")]}
        self.client.find_by_number.return_value = [corporation(until="20230101")]
        self.client.read_finances.return_value = [finance(sales="")]

        found = self.lookup([], stored=stored)

        self.assertEqual((found.payload, found.unchanged), (stored, True))

    def test_다시_읽은_기본정보가_비어서_오면_앞서_모은_값을_남긴다(self):
        stored = {
            "corporation": {**corporation(until="20250101"), "enpRprFnm": "대표"},
            "finances": [],
        }
        self.client.find_by_number.return_value = [
            {**corporation(name="새이름"), "enpRprFnm": ""}
        ]
        self.client.read_finances.return_value = []

        found = _sure(self.lookup([], stored=stored).payload)["corporation"]

        self.assertEqual(
            (found["corpNm"], found["enpRprFnm"], found["lastOpegDt"]),
            ("새이름", "대표", "20261225"),
        )

    def test_통화가_다르면_금액을_섞지_않고_따로_남긴다(self):
        dollar = {**finance(sales="7"), "curCd": "USD"}
        won = finance(sales="")
        stored = {"corporation": corporation(), "finances": [dollar]}
        for rows, expected in (
            ([won], [dollar, won]),
            ([{**won, "curCd": "USD"}], [dollar]),
            # 통화를 모르는 줄로 앞서 모은 값을 덮지 않음
            ([{**won, "curCd": ""}], [dollar, {**won, "curCd": ""}]),
            # 한 응답에 통화만 다른 두 줄
            ([finance(sales="9"), dollar], [dollar, finance(sales="9")]),
        ):
            with self.subTest(rows):
                self.client.read_finances.return_value = rows
                payload = _sure(self.lookup([], stored=stored).payload)
                self.assertEqual(payload["finances"], expected)

    def test_다시_읽은_회사는_새로_확인한_회사로_세지_않는다(self):
        stored = {"corporation": corporation(until="20251225"), "finances": []}
        self.client.find_by_number.return_value = [corporation(until="20261225")]

        found = self.lookup([], stored=stored)

        self.assertTrue(found.unchanged)
        self.assertEqual(
            _sure(found.payload)["corporation"], corporation(until="20261225")
        )

    def test_저장한_법인의_번호가_국민연금과_다르면_실패로_남긴다(self):
        stored = {"corporation": corporation(bzno="9999991234"), "finances": []}
        self.client.find_by_number.return_value = [corporation(bzno="9999991234")]
        with self.assertRaises(GovApiError):
            self.lookup([], stored=stored)

        # 번호가 바뀐 법인은 옛 번호의 줄이 함께 옴
        self.client.find_by_number.return_value = [
            corporation(bzno="9999991234"),
            corporation(until="20230101"),
        ]
        self.assertIsNotNone(self.lookup([], stored=stored).payload)

    def test_다시_읽을_때_자료에서_사라졌으면_앞서_모은_값을_남긴다(self):
        stored = {"corporation": corporation(), "finances": [finance()]}
        self.client.find_by_number.return_value = []
        self.client.read_finances.return_value = []

        found = self.lookup([], stored=stored)

        self.assertEqual((found.payload, found.unchanged), (stored, True))


if __name__ == "__main__":
    unittest.main()
