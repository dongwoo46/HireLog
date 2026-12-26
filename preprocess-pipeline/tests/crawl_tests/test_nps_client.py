# tests/crawl_tests/test_nps_client.py
#
# 응답 모양은 2026-12-27 실제 조회에서 옮김

import json
import traceback
import unittest
from unittest import mock

import requests

from crawl.gov_client import (
    GovApiError,
    GovApiStoppedError,
    GovSchemaChangedError,
)
from crawl.nps_client import NpsClient, NpsMonth, Workplace, WorkplaceSearch

KEY = "s3cret-key"
ITEM = {
    "bzowrRgstNo": "299810****",
    "dataCrtYm": "202611",
    "seq": 6900001,
    "wkplJnngStcd": "1",
    "wkplNm": "주식회사어크로스비",
    "wkplRoadNmDtlAddr": "서울특별시 관악구 관악로",
}
DETAIL = {
    "adptDt": "20200526",
    "crrmmNtcAmt": "26961980",
    "jnngpCnt": 70,
    "vldtVlKrnNm": "응용 소프트웨어 개발 및 공급업",
}
STATUS = {"lssJnngpCnt": 2, "nwAcqzrCnt": 3}


def page(items, total=None, code="00"):
    body = {
        "items": {"item": items} if items else "",
        "totalCount": len(items) if total is None else total,
    }
    return {"response": {"header": {"resultCode": code}, "body": body}}


def answer(payload, status=200):
    text = payload if isinstance(payload, str) else json.dumps(payload)
    return mock.Mock(status_code=status, text=text)


class NpsClientTest(unittest.TestCase):
    def setUp(self):
        self.session = mock.Mock()
        self.sleep = mock.Mock()
        self.client = NpsClient(KEY, session=self.session, sleep=self.sleep)

    def answers(self, *responses):
        self.session.get.side_effect = list(responses)

    def test_사업장을_찾는다(self):
        self.answers(answer(page([ITEM])))

        self.assertEqual(
            self.client.find_workplaces("어크로스비").workplaces,
            [
                Workplace(
                    seq=6900001,
                    month="202611",
                    name="주식회사어크로스비",
                    business_no="299810",
                    address="서울특별시 관악구 관악로",
                    joined=True,
                )
            ],
        )
        self.assertIsNotNone(self.session.get.call_args.kwargs["timeout"])
        self.sleep.assert_called_with(0.3)

    def test_결과가_없거나_한_건이라_목록이_아니어도_읽는다(self):
        self.answers(answer(page([])), answer(page(ITEM, total=1)))

        self.assertEqual(
            self.client.find_workplaces("없는회사"), WorkplaceSearch([], True)
        )
        self.assertEqual(len(self.client.find_workplaces("어크로스비").workplaces), 1)

    def test_여러_쪽이면_모두_읽는다(self):
        self.answers(
            answer(page([ITEM] * 100, total=130)), answer(page([ITEM] * 30, total=130))
        )

        self.assertEqual(len(self.client.find_workplaces("와드").workplaces), 130)
        self.assertEqual(self.session.get.call_args.kwargs["params"]["pageNo"], 2)

    def test_전체_건수보다_적게_오면_다_읽은_것으로_보지_않는다(self):
        for responses in (
            [answer(page([ITEM] * 100, total=130)), answer(page([], total=130))],
            [answer(page([], total=12))],
            # 뒤쪽이 «0건» 으로 와도 앞에서 본 건수를 기준으로 함
            [answer(page([ITEM] * 100, total=130)), answer(page([], total=0))],
        ):
            with self.subTest(responses[-1].text):
                self.answers(*responses)
                with self.assertRaises(GovApiError):
                    self.client.find_workplaces("와드")

    def test_이름이_너무_흔하면_일부만_읽지_않고_알린다(self):
        self.answers(answer(page([ITEM] * 100, total=501)))

        self.assertEqual(
            self.client.find_workplaces("한국"), WorkplaceSearch([], complete=False)
        )

    def test_한_달의_가입자와_고지금액과_입퇴사를_읽는다(self):
        self.answers(answer(page([DETAIL])), answer(page([STATUS])))
        workplace = Workplace(6900001, "202611", "이름", "299810", "주소", True)

        month, detail = self.client.read_month(workplace)

        self.assertEqual(month, NpsMonth(70, 26_961_980, 3, 2))
        self.assertEqual(detail["vldtVlKrnNm"], "응용 소프트웨어 개발 및 공급업")

    def test_쓰는_항목이_사라지면_구조_변경이다(self):
        broken = {key: value for key, value in ITEM.items() if key != "bzowrRgstNo"}
        self.answers(answer(page([broken])), answer({"other": 1}))

        for _ in range(2):
            with self.assertRaises(GovSchemaChangedError):
                self.client.find_workplaces("어크로스비")

    def test_키_오류나_한도_초과면_회차를_멈춘다(self):
        limit = (
            "<OpenAPI_ServiceResponse><cmmMsgHeader>"
            "<returnReasonCode>22</returnReasonCode>"
            "</cmmMsgHeader></OpenAPI_ServiceResponse>"
        )
        for response in (
            answer("Unauthorized", 401),
            answer("API token quota exceeded", 429),
            answer(limit),
            answer(page([], code="30")),
            # 차단된 IP
            answer(page([], code="29")),
        ):
            with self.subTest(response.text[:30]):
                self.answers(response)
                with self.assertRaises(GovApiStoppedError):
                    self.client.find_workplaces("어크로스비")

    def test_일시_오류는_그_회사만_실패다(self):
        for response in (
            answer("", 500),
            answer("<html>"),
            answer(page([], code="99")),
        ):
            with self.subTest(response.status_code):
                self.answers(response)
                with self.assertRaises(GovApiError) as caught:
                    self.client.find_workplaces("어크로스비")
                self.assertNotIsInstance(caught.exception, GovApiStoppedError)

    def test_예외에_키가_든_주소를_남기지_않는다(self):
        self.answers(requests.ConnectionError(f"/x?serviceKey={KEY} failed"))

        try:
            self.client.find_workplaces("어크로스비")
            self.fail("예외가 나야 함")
        except GovApiError as error:
            shown = "".join(traceback.format_exception(error))
        self.assertNotIn(KEY, shown)
        self.assertIn("ConnectionError", shown)


if __name__ == "__main__":
    unittest.main()
