# tests/crawl_tests/test_nps_runner.py

import os
import unittest
from datetime import date
from unittest import mock

import psycopg

from crawl import nps_runner
from crawl.nps_client import (
    GovApiError,
    GovApiStoppedError,
    GovSchemaChangedError,
    NpsMonth,
    Workplace,
    WorkplaceSearch,
)
from crawl.nps_lookup import Lookup, lookup_company
from crawl.nps_repository import NpsTarget
from crawl.nps_runner import NpsResult, judge_nps
from crawl.run_report import RunStatus
from crawl.run_repository import StartedRun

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
    return NpsTarget(1, name, wanted, stored)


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
        self.assertEqual(_sure(found.estimate)["month"], "202611")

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


class RunNpsTest(unittest.TestCase):
    def setUp(self):
        env = mock.patch.dict(os.environ, {"DATA_GO_KR_KEY": "key"})
        env.start()
        self.addCleanup(env.stop)
        self._patch("read_dsn", return_value="dsn")
        self._patch("NpsClient")
        self.targets = self._patch(
            "fetch_nps_targets", return_value=[target("가"), target("나")]
        )
        self.start = self._patch("start_run", return_value=StartedRun(5, False, 0))
        self.finish = self._patch("finish_run")
        self.save = self._patch("save_nps")
        self.no_match = self._patch("save_nps_no_match")
        self.fail_target = self._patch("record_nps_failure", return_value=1)
        self.lookup = self._patch(
            "lookup_company", return_value=Lookup({"months": {}}, None, None)
        )

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(nps_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def run_nps(self):
        nps_runner.run_nps()
        _, _, status, metrics, judgement = self.finish.call_args.args
        return status, metrics, [incident.type for incident in judgement.found]

    def test_모은_값과_못_찾은_이유를_저장하고_실행을_기록한다(self):
        self.lookup.side_effect = [
            Lookup({"months": {}}, {"salary": 1}, None),
            Lookup(None, None, "NO_EVIDENCE"),
        ]

        status, metrics, found = self.run_nps()

        self.save.assert_called_once_with("dsn", 1, {"months": {}}, {"salary": 1})
        self.no_match.assert_called_once_with("dsn", 1, "NO_EVIDENCE")
        self.assertEqual(
            (metrics["saved"], metrics["no_match"]), (1, {"NO_EVIDENCE": 1})
        )
        self.assertEqual((status, found), (RunStatus.SUCCEEDED, []))
        self.start.assert_called_once_with("dsn", "company-gov")

    def test_앞_회차가_멈춰_있었으면_알린다(self):
        self.start.return_value = StartedRun(5, True, 0)

        status, _, found = self.run_nps()

        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["RUN_INTERRUPTED"]))

    def test_읽을_회사가_없으면_기록하지_않는다(self):
        self.targets.return_value = []

        nps_runner.run_nps()

        self.start.assert_not_called()
        self.finish.assert_not_called()

    def test_한_회사가_실패해도_다음_회사를_읽는다(self):
        for error in (
            GovApiError("HTTP 500"),
            psycopg.DataError("s3cret"),
            ValueError("x"),
        ):
            with self.subTest(type(error).__name__):
                self.lookup.side_effect = [
                    error,
                    Lookup({"months": {}}, None, None),
                ]
                with self.assertLogs("crawl.nps_runner", level="WARNING"):
                    status, metrics, found = self.run_nps()
                self.assertEqual((metrics["saved"], metrics["failed"]), (1, 1))
                self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_이미_알린_회사의_반복_실패는_다시_알리지_않는다(self):
        self.fail_target.return_value = 4
        self.lookup.side_effect = [
            GovApiError("HTTP 500"),
            Lookup({"months": {}}, None, None),
        ]

        with self.assertLogs("crawl.nps_runner", level="WARNING"):
            _, metrics, found = self.run_nps()

        self.assertEqual((metrics["failed_again"], found), (1, []))

    def test_키나_한도_문제면_남은_회사를_부르지_않는다(self):
        self.lookup.side_effect = GovApiStoppedError("reason 22")

        with self.assertLogs("crawl.nps_runner", level="ERROR"):
            status, _, found = self.run_nps()

        self.assertEqual(self.lookup.call_count, 1)
        self.fail_target.assert_not_called()
        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_FAILED"]))

    def test_한_회사의_항목만_빠지면_그_회사만_실패하고_계속_읽는다(self):
        self.lookup.side_effect = [
            GovSchemaChangedError("missing: adptDt"),
            Lookup({"months": {}}, None, None),
        ]

        with self.assertLogs("crawl.nps_runner", level="WARNING"):
            status, metrics, found = self.run_nps()

        self.fail_target.assert_called_once()
        self.assertEqual(metrics["saved"], 1)
        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_새_달이_없으면_저장_성공으로_세지_않는다(self):
        self.lookup.return_value = Lookup({"months": {}}, None, None, unchanged=True)

        _, metrics, _ = self.run_nps()

        self.assertEqual((metrics["saved"], metrics["unchanged"]), (0, 2))

    def test_구조가_바뀌면_멈추고_따로_알린다(self):
        self.targets.return_value = [target(str(n)) for n in range(9)]
        self.lookup.side_effect = GovSchemaChangedError("missing: jnngpCnt")

        with self.assertLogs("crawl.nps_runner", level="WARNING"):
            status, _, found = self.run_nps()

        self.assertEqual(self.lookup.call_count, 3)

        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_SCHEMA_CHANGED"]))

    def test_이름_없음이_먼저_나오거나_읽을_회사가_적어도_구조_변경을_알린다(self):
        changed = GovSchemaChangedError("missing: jnngpCnt")
        no_match = Lookup(None, None, "NAME_NOT_FOUND")
        for results, calls in (([no_match] + [changed] * 8, 4), ([changed] * 2, 2)):
            with self.subTest(calls):
                self.lookup.reset_mock()
                self.targets.return_value = [
                    target(str(n)) for n in range(len(results))
                ]
                self.lookup.side_effect = results

                with self.assertLogs("crawl.nps_runner", level="WARNING"):
                    status, _, found = self.run_nps()

                self.assertEqual(self.lookup.call_count, calls)
                self.assertEqual(
                    (status, found), (RunStatus.FAILED, ["NPS_SCHEMA_CHANGED"])
                )

    def test_확인_못_한_회사가_더_많으면_한_회사의_문제로_본다(self):
        self.targets.return_value = [target(str(n)) for n in range(3)]
        self.lookup.side_effect = [
            GovSchemaChangedError("missing: adptDt"),
            Lookup(None, None, "NAME_NOT_FOUND"),
            Lookup(None, None, "NO_EVIDENCE"),
        ]

        with self.assertLogs("crawl.nps_runner", level="WARNING"):
            status, _, found = self.run_nps()

        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_다른_실패가_더_많으면_구조_변경이_아니라_조회_실패로_알린다(self):
        changed = GovSchemaChangedError("missing: adptDt")
        for other in (GovApiError("HTTP 500"), ValueError("x"), psycopg.DataError("x")):
            with self.subTest(type(other).__name__):
                self.targets.return_value = [target(str(n)) for n in range(4)]
                self.lookup.side_effect = [other, other, other, changed]

                with self.assertLogs("crawl.nps_runner", level="WARNING"):
                    status, _, found = self.run_nps()

                self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_키가_없으면_조용히_넘어가지_않는다(self):
        del os.environ["DATA_GO_KR_KEY"]

        with self.assertLogs("crawl.nps_runner", level="ERROR"):
            status, _, found = self.run_nps()

        self.lookup.assert_not_called()
        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_FAILED"]))

    def test_DB_연결이_끊기면_종류만_남기고_멈춘다(self):
        self.save.side_effect = psycopg.OperationalError("password=s3cret")

        with self.assertLogs("crawl.nps_runner", level="ERROR") as logs:
            status, metrics, found = self.run_nps()

        self.assertNotIn("s3cret", "".join(logs.output) + str(metrics))
        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_FAILED"]))


class JudgeTest(unittest.TestCase):
    def types(self, result):
        judgement = judge_nps(result)
        return [incident.type for incident in judgement.found], judgement.healthy

    def test_열_곳_이상_찾아도_하나도_확인하지_못하면_알린다(self):
        found, _ = self.types(
            NpsResult(no_match={"NO_EVIDENCE": 6, "NAME_NOT_FOUND": 4})
        )
        self.assertEqual(found, ["NPS_MATCH_LOW"])

        found, healthy = self.types(NpsResult(no_match={"NO_EVIDENCE": 9}))
        self.assertEqual(found, [])
        self.assertNotIn("NPS_MATCH_LOW", healthy)

    def test_한_곳이라도_저장하면_장애를_푼다(self):
        found, healthy = self.types(NpsResult(saved=1, no_match={"NO_EVIDENCE": 10}))

        self.assertEqual(found, [])
        self.assertEqual(
            healthy,
            ["NPS_FAILED", "NPS_SCHEMA_CHANGED", "NPS_MATCH_LOW", "RUN_INTERRUPTED"],
        )


if __name__ == "__main__":
    unittest.main()
