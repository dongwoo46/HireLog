# tests/crawl_tests/test_venture_lookup.py

import unittest
from datetime import date
from unittest import mock

from crawl.gov_repository import GovTarget
from crawl.nps_match import normalize_name
from crawl.venture_lookup import lookup_certificate

TODAY = date(2026, 12, 27)


def row(name="㈜가나", owner="최**", address="서울 강남구", start="2025-12-29", **over):
    return {
        "업체명": name,
        "대표자명(익명)": owner,
        "벤처확인유형": "벤처투자유형",
        "주소": address,
        "벤처유효시작일": start,
        **over,
    }


def wanted(address="서울 강남구 테헤란로 1", owner=None):
    return {
        "info": {"address": {"full_location": address}},
        "summary": {"detail": {"ownerName": owner}},
    }


def _payload_of(found):
    if found.payload is None:
        raise AssertionError(f"값이 있어야 함: {found.reason}")
    return found.payload


class LookupCertificateTest(unittest.TestCase):
    def setUp(self):
        self.client = mock.Mock()
        self.client.listed_on.return_value = "2026-05-21"
        self.publish(row())

    def publish(self, *rows):
        self.client.find_by_name.side_effect = lambda name: [
            item
            for item in rows
            if normalize_name(item["업체명"]) == normalize_name(name)
        ]

    def lookup(self, name="가나", **payloads):
        payloads = {"WANTED": wanted(), **payloads}
        return lookup_certificate(self.client, GovTarget(1, name, payloads), TODAY)

    def test_이름과_시군구가_같으면_확인서를_저장한다(self):
        found = self.lookup()

        self.assertEqual(
            found.payload,
            {
                "listed_on": "2026-05-21",
                "evidence": ["DISTRICT"],
                "certificates": [row()],
            },
        )
        self.assertFalse(found.unchanged)

    def test_대표자_성도_같으면_근거에_더한다(self):
        found = self.lookup(WANTED=wanted(owner="홍길동, 최가나"))

        self.assertEqual(_payload_of(found)["evidence"], ["DISTRICT", "REPRESENTATIVE"])

    def test_원티드_주소와_달라도_국민연금이나_금융위_주소와_같으면_저장한다(self):
        moved = wanted("경기 성남시 분당구 판교로 1")
        for source, payload in (
            ("NPS", {"workplace": {"address": "서울특별시 강남구 선릉로"}}),
            (
                "FSC",
                {
                    "corporation": {
                        "enpBsadr": "서울특별시 강남구 선릉로 1",
                        "enpRprFnm": "",
                    }
                },
            ),
        ):
            with self.subTest(source):
                self.assertIsNotNone(
                    self.lookup(WANTED=moved, **{source: payload}).payload
                )
        self.assertEqual(self.lookup(WANTED=moved).reason, "NO_EVIDENCE")

    def test_대표자_성이_다르면_다른_회사로_본다(self):
        self.assertEqual(
            self.lookup(WANTED=wanted(owner="김가나")).reason, "NO_EVIDENCE"
        )
        corporation = {"enpBsadr": "", "enpRprFnm": "김가나"}
        self.assertEqual(
            self.lookup(FSC={"corporation": corporation}).reason, "NO_EVIDENCE"
        )

    def test_영문_대표자는_성을_비교하지_않는다(self):
        self.publish(row(owner="J**"))
        found = self.lookup(WANTED=wanted(owner="정가나"))
        self.assertEqual(_payload_of(found)["evidence"], ["DISTRICT"])

        self.publish(row(owner="정**"))
        found = self.lookup(WANTED=wanted(owner="John Doe"))
        self.assertEqual(_payload_of(found)["evidence"], ["DISTRICT"])

    def test_같은_구에_이름이_같은_회사가_여럿이면_대표자로_가리고_못_가리면_비운다(
        self,
    ):
        self.publish(row(owner="최**"), row(owner="박**"))

        self.assertEqual(self.lookup().reason, "SEVERAL_MATCHED")
        found = self.lookup(WANTED=wanted(owner="박가나"))
        self.assertEqual(_payload_of(found)["certificates"], [row(owner="박**")])

    def test_시도를_뺀_주소와_시군구가_없는_세종을_가린다(self):
        self.publish(row(address="대구광역시 중구"))
        self.assertEqual(
            self.lookup(WANTED=wanted("중구 세종대로 1")).reason, "NO_EVIDENCE"
        )

        self.publish(row(address="세종 조치원읍"))
        self.assertIsNotNone(
            self.lookup(WANTED=wanted("세종특별자치시 한누리대로 1")).payload
        )

    def test_괄호_앞_이름으로_없으면_괄호_안_이름으로_찾는다(self):
        self.assertIsNotNone(self.lookup(name="서비스(가나)").payload)

    def test_명단에_없는_회사는_정상적인_없음이다(self):
        self.assertEqual(self.lookup(name="없는회사").reason, "NOT_LISTED")

    def test_원티드_수치가_없는_회사도_주소로_찾는다(self):
        found = self.lookup(WANTED={**wanted(), "summary": None})

        self.assertIsNotNone(found.payload)

    def test_다시_읽을_때_새_확인서만_더하고_명단에서_빠져도_남긴다(self):
        stored = self.lookup().payload
        self.assertEqual(self.lookup(VENTURE=stored), (stored, None, True, {}))

        self.publish()
        self.assertEqual(self.lookup(VENTURE=stored), (stored, None, True, {}))

        self.client.listed_on.return_value = "2027-05-21"
        renewed = row(start="2028-12-29")
        self.publish(renewed)
        found = self.lookup(VENTURE=stored)
        self.assertFalse(found.unchanged)
        self.assertEqual(_payload_of(found)["listed_on"], "2027-05-21")
        self.assertEqual(_payload_of(found)["certificates"], [renewed, row()])


if __name__ == "__main__":
    unittest.main()
