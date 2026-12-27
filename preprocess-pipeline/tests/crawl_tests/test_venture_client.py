# tests/crawl_tests/test_venture_client.py
#
# 응답 모양은 2026-12-27 실제 조회에서 옮김

import json
import unittest
from unittest import mock

import requests

from crawl.gov_client import GovApiStoppedError, GovSchemaChangedError
from crawl.venture_client import VentureClient

PAGE = """<input type="hidden" id="publicDataDetailPk" name="publicDataDetailPk"
 value="uddi:47b202c9-f0bb-43b4-949c-ebe9ef56ef02" />"""
HEADER = (
    "연번,업체명,대표자명(익명),벤처확인유형,지역,주소,업종분류(기보),업종명(11차),"
    "주생산품,벤처유효시작일,벤처유효종료일,벤처확인기관,신규_재확인"
)
FIRST = (
    "1,주식회사 디플리,이**,혁신성장유형,서울,서울특별시 마포구,정보처리S/W,"
    "그 외 기타 정보 서비스업,소프트웨어,2023-06-07,2026-06-06,벤처기업확인기관,재확인"
)
SECOND = (
    "2,㈜가나,최**,벤처투자유형,서울,서울 강남구,제조업,화장품 제조업,"
    '"화장품, 비누",2025-12-29,2028-12-28,벤처기업확인기관,신규'
)


def answer(text, status_code=200):
    return mock.Mock(status_code=status_code, text=text)


def file_info(count="2", name="중소벤처기업부_벤처기업명단_20260521"):
    return answer(
        json.dumps(
            {
                "status": True,
                "atchFileId": "FILE_000000003648993",
                "fileDetailSn": "1",
                "fileDataRegistVO": {"atchFileCo": count, "dataNm": name},
            }
        )
    )


def csv_file(*lines):
    return answer("\ufeff" + "\r\n".join(lines) + "\r\n")


class VentureClientTest(unittest.TestCase):
    def setUp(self):
        self.session = mock.Mock()
        self.client = VentureClient(session=self.session)

    def test_지금_파일의_번호를_얻어_명단을_읽는다(self):
        self.session.get.side_effect = [
            answer(PAGE),
            file_info(),
            csv_file(HEADER, FIRST, SECOND),
        ]

        self.assertEqual(self.client.listed_on(), "2026-05-21")
        found = self.client.find_by_name("(주)가나")

        self.assertEqual(len(found), 1)
        self.assertEqual(found[0]["업체명"], "㈜가나")
        self.assertEqual(found[0]["주생산품"], "화장품, 비누")
        self.assertEqual(self.client.find_by_name("없는회사"), [])
        # 회사마다 다시 받지 않음
        calls = self.session.get.call_args_list
        self.assertEqual(len(calls), 3)
        self.assertEqual(
            calls[1].kwargs["params"],
            {
                "publicDataPk": "15084581",
                "publicDataDetailPk": "uddi:47b202c9-f0bb-43b4-949c-ebe9ef56ef02",
            },
        )
        self.assertEqual(
            calls[2].kwargs["params"],
            {"atchFileId": "FILE_000000003648993", "fileDetailSn": "1"},
        )

    def test_덜_받은_명단으로_없음을_판정하지_않는다(self):
        self.session.get.side_effect = [
            answer(PAGE),
            file_info(count="3"),
            csv_file(HEADER, FIRST, SECOND),
        ]

        with self.assertRaisesRegex(GovApiStoppedError, "2 of 3"):
            self.client.find_by_name("가나")

    def test_업체명을_가린_명단으로_없음을_판정하지_않는다(self):
        masked = [FIRST.replace("주식회사 디플리", "디**")] * 5
        self.session.get.side_effect = [
            answer(PAGE),
            file_info(count="5"),
            csv_file(HEADER, *masked),
        ]

        with self.assertRaisesRegex(GovSchemaChangedError, "업체명"):
            self.client.find_by_name("디플리")

    def test_구조가_바뀐_파일을_회사마다_다시_받지_않는다(self):
        self.session.get.side_effect = [answer("<html></html>")]

        for _ in range(2):
            with self.assertRaises(GovSchemaChangedError):
                self.client.find_by_name("가나")

        self.assertEqual(self.session.get.call_count, 1)

    def test_줄이_하나도_없는_명단은_쓰지_않는다(self):
        self.session.get.side_effect = [
            answer(PAGE),
            file_info(count="0"),
            csv_file(HEADER),
        ]

        with self.assertRaises(GovApiStoppedError):
            self.client.find_by_name("가나")

    def test_파일을_못_받으면_회사마다_다시_받지_않고_멈춘다(self):
        for failure in (answer("", 500), requests.Timeout("x"), answer("", 403)):
            with self.subTest(failure):
                self.session.get.side_effect = [failure]
                with self.assertRaises(GovApiStoppedError):
                    self.client.find_by_name("가나")

    def test_쓰는_항목이_사라지면_구조_변경으로_알린다(self):
        good = [answer(PAGE), file_info(), csv_file(HEADER, FIRST, SECOND)]
        broken = {
            "publicDataDetailPk": [answer("<html></html>")],
            "atchFileId": [good[0], answer("{}")],
            "dataNm": [good[0], file_info(name="벤처기업명단")],
            "atchFileCo": [good[0], file_info(count="")],
            "벤처확인유형": [
                good[0],
                good[1],
                csv_file(HEADER.replace("벤처확인유형", "유형"), FIRST, SECOND),
            ],
            "columns": [good[0], good[1], csv_file(HEADER, FIRST, SECOND + ",더")],
            "not CSV": [
                good[0],
                good[1],
                csv_file(HEADER, FIRST, '2,"' + "가" * 140_000),
            ],
        }
        for missing, answers in broken.items():
            with self.subTest(missing):
                self.session.get.side_effect = answers
                with self.assertRaisesRegex(GovSchemaChangedError, missing):
                    VentureClient(session=self.session).find_by_name("가나")


if __name__ == "__main__":
    unittest.main()
