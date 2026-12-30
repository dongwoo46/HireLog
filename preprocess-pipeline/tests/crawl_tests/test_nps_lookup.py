# tests/crawl_tests/test_nps_lookup.py

import unittest
from datetime import date
from unittest import mock

from crawl.gov_repository import GovTarget
from crawl.nps_client import NpsMonth, Workplace, WorkplaceSearch
from crawl.nps_lookup import lookup_company

TODAY = date(2026, 12, 27)
WANTED = {
    "info": {"address": {"full_location": "서울 관악구 관악로 158"}},
    "summary": {"employee": {"total": 70, "source": "NPS"}},
}
DETAIL = {"vldtVlKrnNm": "소프트웨어", "adptDt": "20200526"}


def workplace(
    month="202611",
    name="(주)가나",
    no="111111",
    address="서울특별시 관악구 관악로",
    joined=True,
):
    return Workplace(int(month + no[:1]), month, name, no, address, joined)


def _sure(value):
    if value is None:
        raise AssertionError("값이 있어야 함")
    return value


def target(name="가나", wanted=WANTED, stored=None):
    payloads = {"WANTED": wanted}
    return GovTarget(
        1, name, payloads if stored is None else {**payloads, "NPS": stored}
    )


class LookupTest(unittest.TestCase):
    def setUp(self):
        self.client = mock.Mock()
        self.employees = {}
        self.client.read_month.side_effect = lambda place: (
            NpsMonth(self.employees.get(place.business_no, 30), 9_500_000, 1, 2),
            DETAIL,
        )

    def lookup(self, places, **kwargs):
        self.client.find_workplaces.side_effect = lambda name: WorkplaceSearch(
            places(name) if callable(places) else places, complete=True
        )
        return lookup_company(self.client, target(**kwargs), TODAY)

    def test_주소가_같으면_달마다_저장한다(self):
        found = self.lookup([workplace("202611"), workplace("202610")])

        self.assertEqual(_sure(found.payload)["match"]["evidence"], ["ADDRESS"])
        self.assertEqual(_sure(found.payload)["match"]["business_no"], "111111")
        self.assertEqual(
            _sure(found.payload)["workplace"],
            {
                "name": "(주)가나",
                "address": "서울특별시 관악구 관악로",
                "industry": "소프트웨어",
                "joined_on": "20200526",
            },
        )
        self.assertEqual(
            _sure(found.payload)["months"]["202610"],
            {"employees": 30, "amount": 9_500_000, "hired": 1, "left": 2},
        )
        self.assertEqual(_sure(found.derived.get("ESTIMATE"))["month"], "202611")

    def test_주소가_달라도_사원_수가_같으면_저장한다(self):
        self.employees["111111"] = 70

        found = self.lookup([workplace(address="서울특별시 강남구 테헤란로")])

        self.assertEqual(_sure(found.payload)["match"]["evidence"], ["EMPLOYEES"])

    def test_근거가_없으면_이름이_같은_곳이_하나여도_저장하지_않는다(self):
        found = self.lookup([workplace(address="서울특별시 강남구 테헤란로")])

        self.assertIsNone(found.payload)
        self.assertEqual(found.reason, "NO_EVIDENCE")

    def test_이름이_같은_두_곳은_근거가_있는_한_곳만_저장한다(self):
        other = workplace(no="222222", address="부산광역시 중구 중앙로")

        self.assertEqual(
            _sure(self.lookup([other, workplace()]).payload)["match"]["business_no"],
            "111111",
        )
        self.employees["222222"] = 70
        self.assertEqual(self.lookup([other, workplace()]).reason, "SEVERAL_MATCHED")

    def test_이름_일부만_같거나_탈퇴했거나_오래된_사업장은_버린다(self):
        cases = (
            [workplace(name="가나다")],
            [workplace("202611", joined=False), workplace("202610")],
            [workplace("202605")],
            [],
        )
        for places in cases:
            with self.subTest(places):
                self.assertEqual(self.lookup(places).reason, "NAME_NOT_FOUND")

    def test_괄호_앞_이름으로_없으면_괄호_안_이름으로_찾는다(self):
        found = self.lookup(
            lambda name: [workplace()] if name == "가나" else [], name="라마(가나)"
        )

        self.assertIsNotNone(found.payload)

    def test_흔한_이름은_이유를_남긴다(self):
        self.client.find_workplaces.side_effect = None
        self.client.find_workplaces.return_value = WorkplaceSearch([], complete=False)
        stored = {"match": {"business_no": "111111"}, "months": {}}

        self.assertEqual(
            lookup_company(self.client, target(), TODAY).reason, "TOO_MANY_WORKPLACES"
        )
        self.assertEqual(
            lookup_company(self.client, target(stored=stored), TODAY).payload, stored
        )

    def test_같은_달에_다른_사업장이_여럿이면_어느_곳인지_몰라_저장하지_않는다(self):
        branch = workplace()._replace(seq=9, address="서울특별시 강남구 테헤란로")

        self.assertEqual(self.lookup([workplace(), branch]).reason, "SEVERAL_MATCHED")

    def test_같은_줄이_두_번_와도_한_번만_센다(self):
        found = self.lookup([workplace(), workplace()])

        self.assertEqual(_sure(found.payload)["months"]["202611"]["employees"], 30)

    def test_앞_이름의_회사가_근거가_없으면_괄호_안_이름도_찾는다(self):
        other = workplace(name="라마", no="222222", address="부산광역시 중구 중앙로")
        found = self.lookup(
            lambda name: [other] if name == "라마" else [workplace()],
            name="라마(가나)",
        )

        self.assertEqual(_sure(found.payload)["match"]["business_no"], "111111")

    def test_다시_읽을_때는_새_달만_부르고_옛_달을_남긴다(self):
        old = {"employees": 5, "amount": 1, "hired": 0, "left": 0}
        stored = {
            "match": {"business_no": "111111", "evidence": ["EMPLOYEES"]},
            "workplace": {"name": "(주)가나"},
            "months": {"202511": old, "202610": old},
        }

        # 이사해서 주소 근거가 없어도 앞서 확인한 사업자번호로 이어 감
        moved = "서울특별시 강남구 테헤란로"
        found = self.lookup(
            [workplace("202611", address=moved), workplace("202610")], stored=stored
        )

        self.assertEqual(self.client.read_month.call_count, 1)
        self.assertEqual(
            sorted(_sure(found.payload)["months"]), ["202511", "202610", "202611"]
        )
        self.assertEqual(_sure(found.payload)["months"]["202511"], old)
        self.assertEqual(_sure(found.payload)["match"]["evidence"], ["EMPLOYEES"])

    def test_다시_읽을_때_사업장이_안_보여도_저장한_값을_남긴다(self):
        stored = {
            "match": {"business_no": "111111", "evidence": ["ADDRESS"]},
            "workplace": {"name": "(주)가나"},
            "months": {
                "202610": {"employees": 10, "amount": 950_000, "hired": 0, "left": 0}
            },
        }

        found = self.lookup([], stored=stored)

        self.assertEqual(found.payload, stored)


CHOSEN = {
    "name": "(주)가나",
    "businessNo": "111111",
    "address": "서울특별시 관악구 관악로",
}


class ChosenWorkplaceTest(unittest.TestCase):
    """국민연금에서 회원이 고른 사업장. 원티드 값이 없음"""

    def setUp(self):
        self.client = mock.Mock()
        self.client.read_month.side_effect = lambda place: (
            NpsMonth(30, 9_500_000, 1, 2),
            DETAIL,
        )

    def lookup(self, places, stored=None):
        self.client.find_workplaces.return_value = WorkplaceSearch(
            places, complete=True
        )
        payloads = {"CHOSEN": CHOSEN}
        if stored is not None:
            payloads["NPS"] = stored
        return lookup_company(self.client, GovTarget(1, "(주)가나", payloads), TODAY)

    def test_고른_번호와_주소의_사업장만_저장한다(self):
        branch = workplace("202611", address="부산광역시 중구 중앙로")
        other = workplace("202611", no="222222")

        found = self.lookup([workplace("202611"), branch._replace(seq=1), other])

        self.assertEqual(
            _sure(found.payload)["match"],
            {"business_no": "111111", "evidence": ["CHOSEN"]},
        )
        self.assertEqual(
            _sure(found.payload)["workplace"]["address"], "서울특별시 관악구 관악로"
        )
        self.assertEqual(self.client.read_month.call_count, 1)

    def test_고른_주소의_사업장이_없으면_저장하지_않는다(self):
        found = self.lookup([workplace(address="부산광역시 중구 중앙로")])

        self.assertEqual((found.payload, found.reason), (None, "NAME_NOT_FOUND"))

    def test_다시_읽을_때_같은_번호의_지점과_섞이지_않는다(self):
        stored = {
            "match": {"business_no": "111111", "evidence": ["CHOSEN"]},
            "workplace": {"name": "(주)가나"},
            "months": {},
        }
        branch = workplace("202611", address="부산광역시 중구 중앙로")._replace(seq=1)

        found = self.lookup([branch, workplace("202611")], stored=stored)

        self.assertEqual(
            _sure(found.payload)["workplace"]["address"], "서울특별시 관악구 관악로"
        )

    def test_다시_읽을_때_다른_지점만_있는_달은_더하지_않는다(self):
        old = {"employees": 30, "amount": 1, "hired": 0, "left": 0}
        stored = {
            "match": {"business_no": "111111", "evidence": ["CHOSEN"]},
            "workplace": {"name": "(주)가나"},
            "months": {"202610": old},
        }

        found = self.lookup(
            [workplace("202611", address="부산광역시 중구 중앙로")], stored=stored
        )

        self.assertEqual(found.payload, stored)

    def test_번호와_주소가_같아도_고른_이름의_사업장만_읽는다(self):
        daily = workplace("202611", name="(주)가나(일용)")._replace(seq=1)

        found = self.lookup([workplace("202611"), daily])

        self.assertEqual(list(_sure(found.payload)["months"]), ["202611"])

    def test_이름을_고치지_않고_한_번만_찾는다(self):
        self.lookup([workplace()])

        self.client.find_workplaces.assert_called_once_with("(주)가나")

    def test_이름과_주소가_같은_곳이_둘이면_저장하지_않는다(self):
        found = self.lookup([workplace(), workplace()._replace(seq=1)])

        self.assertEqual((found.payload, found.reason), (None, "SEVERAL_MATCHED"))


class ChosenWithWantedTest(unittest.TestCase):
    """목록에서 추가한 회사는 원티드와 고른 사업장을 모두 가짐"""

    # 원티드 주소와 다른 곳을 고른 경우
    OTHER = {
        "name": "(주)다라",
        "businessNo": "222222",
        "address": "부산광역시 중구 중앙로",
    }

    def setUp(self):
        self.client = mock.Mock()
        self.client.read_month.side_effect = lambda place: (
            NpsMonth(30, 9_500_000, 1, 2),
            DETAIL,
        )
        self.places = {
            "(주)가나": [workplace()],
            "가나": [workplace()],
            "(주)다라": [
                workplace(name="(주)다라", no="222222", address=self.OTHER["address"])
            ],
        }
        self.client.find_workplaces.side_effect = lambda name: WorkplaceSearch(
            self.places.get(name, []), complete=True
        )

    def lookup(self, chosen, stored=None):
        payloads = {"WANTED": WANTED, "CHOSEN": chosen}
        if stored is not None:
            payloads["NPS"] = stored
        return lookup_company(self.client, GovTarget(1, "가나", payloads), TODAY)

    def stored(self, number, evidence):
        match = {"business_no": number, "evidence": evidence}
        return {"match": match, "workplace": {"name": "(주)가나"}, "months": {}}

    def test_원티드_근거가_있는_고른_사업장은_채택한다(self):
        found = self.lookup(CHOSEN)

        self.assertEqual(
            _sure(found.payload)["match"],
            {"business_no": "111111", "evidence": ["CHOSEN", "ADDRESS"]},
        )

    def test_원티드_근거가_없는_고른_사업장은_버리고_이름으로_대조한다(self):
        found = self.lookup(self.OTHER)

        self.assertEqual(
            _sure(found.payload)["match"],
            {"business_no": "111111", "evidence": ["ADDRESS"]},
        )
        # 버린 사업장이 중복 확인, 검색 별칭, 벤처 대조에 남지 않게 함
        self.assertEqual(
            (found.rejects_chosen, found.also_withdrawn), (True, ("VENTURE",))
        )

    def test_이름으로_대조해_저장한_값은_고른_사업장과_섞지_않고_이어_읽는다(self):
        found = self.lookup(self.OTHER, stored=self.stored("111111", ["ADDRESS"]))

        self.assertEqual(
            _sure(found.payload)["workplace"]["address"], "서울특별시 관악구 관악로"
        )
        self.client.find_workplaces.assert_called_once_with("가나")

    def test_원티드를_모으기_전에_저장한_값은_한_번_대조해_근거를_남긴다(self):
        found = self.lookup(CHOSEN, stored=self.stored("111111", ["CHOSEN"]))

        self.assertEqual(
            _sure(found.payload)["match"]["evidence"], ["CHOSEN", "ADDRESS"]
        )

    def test_대조해_근거가_없으면_저장한_값과_그_값으로_모은_출처를_거둔다(self):
        found = self.lookup(self.OTHER, stored=self.stored("222222", ["CHOSEN"]))

        self.assertEqual(
            (found.payload, found.reason, found.withdrawn),
            (None, "NO_EVIDENCE", True),
        )
        self.assertEqual(found.also_withdrawn, ("ESTIMATE", "FSC", "DART", "VENTURE"))
        self.assertTrue(found.rejects_chosen)


if __name__ == "__main__":
    unittest.main()
