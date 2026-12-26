# tests/crawl_tests/test_fsc_client.py
#
# 응답 모양은 2026-12-27 실제 조회에서 옮김

import json
import unittest
from unittest import mock

from crawl.fsc_client import FscClient
from crawl.gov_client import GovSchemaChangedError

CORPORATION = {
    "crno": "1911110054234",
    "corpNm": "주식회사 크몽",
    "bzno": "6138165278",
    "lastOpegDt": "20261225",
    "enpRprFnm": "박현호",
    "corpRegMrktDcdNm": "기타",
    "enpBsadr": "서울특별시 서초구 사임당로 157 3층(서초동, 릿타워)",
    "enpEstbDt": "20120601",
    "enpEmpeCnt": "0",
    "enpPn1AvgSlryAmt": "0",
    "fssCorpUnqNo": "01369548",
}
FINANCE = {
    "crno": "1911110054234",
    "bizYear": "2018",
    "basDt": "20181231",
    "fnclDcd": "120",
    "curCd": "KRW",
    "enpSaleAmt": "5578967000",
    "enpBzopPft": "-3485570000",
    "enpCrtmNpf": "-3988859000",
}


def answer(items, total=None):
    count = len(items) if total is None else total
    body = {"items": {"item": items}, "totalCount": count}
    payload = {"response": {"header": {"resultCode": "00"}, "body": body}}
    return mock.Mock(status_code=200, text=json.dumps(payload))


class FscClientTest(unittest.TestCase):
    def setUp(self):
        self.session = mock.Mock()
        self.client = FscClient("key", session=self.session, sleep=mock.Mock())

    def test_이름으로_법인을_찾는다(self):
        self.session.get.return_value = answer([CORPORATION])

        self.assertEqual(self.client.find_by_name("크몽"), [CORPORATION])
        call = self.session.get.call_args
        self.assertTrue(
            call.args[0].endswith("/GetCorpBasicInfoService_V2/getCorpOutline_V2")
        )
        self.assertEqual(
            (call.kwargs["params"]["corpNm"], call.kwargs["params"]["resultType"]),
            ("크몽", "json"),
        )

    def test_이름이_너무_흔하면_일부만_읽지_않고_알린다(self):
        self.session.get.return_value = answer([CORPORATION], total=501)

        self.assertIsNone(self.client.find_by_name("한국"))

    def test_법인번호로_기본정보와_재무를_읽고_다른_법인의_줄은_버린다(self):
        other = {"crno": "9999999999999"}
        self.session.get.side_effect = [
            answer([CORPORATION, {**CORPORATION, **other}]),
            answer([FINANCE, {**FINANCE, **other}]),
        ]

        self.assertEqual(self.client.find_by_number("1911110054234"), [CORPORATION])
        self.assertEqual(self.client.read_finances("1911110054234"), [FINANCE])

    def test_쓰는_항목이_사라지면_구조_변경이다(self):
        for row, read in (
            (CORPORATION, self.client.find_by_name),
            (CORPORATION, self.client.find_by_number),
            (FINANCE, self.client.read_finances),
        ):
            for key in row:
                with self.subTest(key):
                    broken = {name: row[name] for name in row if name != key}
                    self.session.get.return_value = answer([broken])
                    with self.assertRaises(GovSchemaChangedError):
                        read("1911110054234")


if __name__ == "__main__":
    unittest.main()
