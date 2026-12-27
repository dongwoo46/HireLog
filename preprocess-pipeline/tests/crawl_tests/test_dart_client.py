# tests/crawl_tests/test_dart_client.py
#
# 응답 모양은 2026-12-27 실제 조회에서 옮김

import json
import unittest
from unittest import mock

import requests

from crawl.dart_client import DartClient
from crawl.gov_client import GovApiError, GovApiStoppedError, GovSchemaChangedError

COMPANY = {
    "corp_code": "00492353",
    "corp_name": "(주)파이오링크",
    "stock_code": "170790",
    "corp_cls": "K",
    "jurir_no": "1101112035578",
    "bizr_no": "1198141089",
}
FINANCE = {
    "rcept_no": "20260320000730",
    "bsns_year": "2025",
    "corp_code": "00492353",
    "fs_div": "CFS",
    "sj_div": "IS",
    "account_nm": "매출액",
    "thstrm_dt": "2025.01.01 ~ 2025.12.31",
    "thstrm_amount": "65,634,922,825",
    "currency": "KRW",
}
EMPLOYEE = {
    "rcept_no": "20260320000730",
    "corp_code": "00492353",
    "fo_bbm": "연구직",
    "sexdstn": "남",
    "sm": "95",
    "jan_salary_am": "62,000,000",
    "stlm_dt": "2025-12-31",
}


def answer(payload, status_code=200):
    return mock.Mock(status_code=status_code, text=json.dumps(payload))


def rows(*items):
    return answer({"status": "000", "message": "정상", "list": list(items)})


class DartClientTest(unittest.TestCase):
    def setUp(self):
        self.session = mock.Mock()
        self.client = DartClient("k3y", session=self.session, sleep=mock.Mock())

    def test_회사와_사업보고서의_재무와_직원을_읽는다(self):
        self.session.get.side_effect = [
            answer({"status": "000", "message": "정상", **COMPANY}),
            rows(FINANCE),
            rows(EMPLOYEE),
        ]

        company = self.client.read_company("00492353")
        self.assertEqual({key: company[key] for key in COMPANY}, COMPANY)
        self.assertEqual(self.client.read_finances("00492353", 2025), [FINANCE])
        self.assertEqual(self.client.read_employees("00492353", 2025), [EMPLOYEE])

        calls = self.session.get.call_args_list
        self.assertEqual(
            [call.args[0].rsplit("/", 1)[-1] for call in calls],
            ["company.json", "fnlttSinglAcnt.json", "empSttus.json"],
        )
        self.assertEqual(
            calls[1].kwargs["params"],
            {
                "crtfc_key": "k3y",
                "corp_code": "00492353",
                "bsns_year": "2025",
                "reprt_code": "11011",
            },
        )

    def test_다른_회사의_줄이_오면_없음이_아니라_실패다(self):
        for row, read in (
            (FINANCE, self.client.read_finances),
            (EMPLOYEE, self.client.read_employees),
        ):
            self.session.get.return_value = rows(row, {**row, "corp_code": "9"})
            with self.assertRaises(GovApiError):
                read("00492353", 2025)

    def test_자료가_없으면_비어_있다(self):
        self.session.get.return_value = answer(
            {"status": "013", "message": "조회된 데이타가 없습니다."}
        )

        self.assertEqual(self.client.read_company("1"), {})
        self.assertEqual(self.client.read_finances("1", 2025), [])
        self.assertEqual(self.client.read_employees("1", 2025), [])

    def test_키나_한도나_점검_문제면_멈춘다(self):
        for code in ("010", "011", "012", "020", "800", "901"):
            with self.subTest(code):
                self.session.get.return_value = answer({"status": code, "message": ""})
                with self.assertRaises(GovApiStoppedError):
                    self.client.read_finances("1", 2025)
        self.session.get.return_value = answer({}, status_code=403)
        with self.assertRaises(GovApiStoppedError):
            self.client.read_finances("1", 2025)

    def test_그_밖의_오류는_이번_회사만_실패한다(self):
        for response in (
            answer({"status": "900", "message": ""}),
            answer({}, status_code=500),
            mock.Mock(status_code=200, text="<html>"),
        ):
            with self.subTest(response.text):
                self.session.get.return_value = response
                with self.assertRaises(GovApiError):
                    self.client.read_finances("1", 2025)

    def test_연결_오류에_키를_남기지_않는다(self):
        self.session.get.side_effect = requests.ConnectionError("crtfc_key=k3y")

        with self.assertRaises(GovApiError) as caught:
            self.client.read_finances("1", 2025)

        self.assertNotIn("k3y", str(caught.exception))
        self.assertTrue(caught.exception.__suppress_context__)

    def test_쓰는_항목이_사라지면_구조_변경이다(self):
        cases = (
            (EMPLOYEE, ("corp_code", "fo_bbm", "sm", "jan_salary_am", "stlm_dt")),
            (
                FINANCE,
                (
                    "corp_code",
                    "fs_div",
                    "sj_div",
                    "account_nm",
                    "thstrm_dt",
                    "currency",
                ),
            ),
        )
        reads = (self.client.read_employees, self.client.read_finances)
        for (row, keys), read in zip(cases, reads):
            for key in keys:
                with self.subTest(key):
                    self.session.get.return_value = rows(
                        {name: row[name] for name in row if name != key}
                    )
                    with self.assertRaises(GovSchemaChangedError):
                        read("00492353", 2025)
        for payload in ({"message": "정상"}, {"status": "000"}):
            with self.subTest(payload):
                self.session.get.return_value = answer(payload)
                with self.assertRaises(GovSchemaChangedError):
                    self.client.read_finances("1", 2025)


if __name__ == "__main__":
    unittest.main()
