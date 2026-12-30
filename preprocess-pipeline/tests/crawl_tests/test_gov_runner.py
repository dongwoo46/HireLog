# tests/crawl_tests/test_gov_runner.py

import os
import unittest
from dataclasses import replace
from unittest import mock

import psycopg

from crawl import gov_runner
from crawl.gov_client import (
    GovApiError,
    GovApiStoppedError,
    GovSchemaChangedError,
)
from crawl.gov_repository import GovTarget, Lookup
from crawl.gov_runner import GovResult, GovSource, judge_gov
from crawl.gov_sources import GOV_SOURCES
from crawl.run_report import RunStatus
from crawl.run_repository import StartedRun


def target(name="가나"):
    return GovTarget(1, name, {})


def source(lookup=None):
    return GovSource(
        code="NPS",
        label="국민연금",
        job_name="company-gov",
        key_name="DATA_GO_KR_KEY",
        basis="WANTED",
        open_client=mock.Mock(),
        lookup=lookup or mock.Mock(),
    )


class RunGovSourceTest(unittest.TestCase):
    def setUp(self):
        env = mock.patch.dict(os.environ, {"DATA_GO_KR_KEY": "key"})
        env.start()
        self.addCleanup(env.stop)
        self._patch("read_dsn", return_value="dsn")
        self.targets = self._patch(
            "fetch_gov_targets", return_value=[target("가"), target("나")]
        )
        self.start = self._patch("start_run", return_value=StartedRun(5, False, 0))
        self.finish = self._patch("finish_run")
        self.save = self._patch("save_gov_data")
        self.no_match = self._patch("save_no_match")
        self.withdraw = self._patch("withdraw_gov_data")
        self.fail_target = self._patch("record_gov_failure", return_value=1)
        self.lookup = mock.Mock(return_value=Lookup({"months": {}}))
        self.source = source(self.lookup)

    def _patch(self, name, **kwargs):
        patcher = mock.patch.object(gov_runner, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def run_source(self):
        gov_runner.run_gov_source(self.source)
        _, _, status, metrics, judgement = self.finish.call_args.args
        return status, metrics, [incident.type for incident in judgement.found]

    def test_모은_값과_못_찾은_이유를_저장하고_실행을_기록한다(self):
        self.lookup.side_effect = [
            Lookup({"months": {}}, derived={"ESTIMATE": {"salary": 1}}),
            Lookup(reason="NO_EVIDENCE"),
        ]

        status, metrics, found = self.run_source()

        self.save.assert_called_once_with(
            "dsn", 1, {"NPS": {"months": {}}, "ESTIMATE": {"salary": 1}}
        )
        self.targets.assert_called_once_with("dsn", "NPS", "WANTED", 20)
        self.no_match.assert_called_once_with("dsn", 1, "NPS", "NO_EVIDENCE")
        self.assertEqual(
            (metrics["saved"], metrics["no_match"]), (1, {"NO_EVIDENCE": 1})
        )
        self.assertEqual((status, found), (RunStatus.SUCCEEDED, []))
        self.start.assert_called_once_with("dsn", "company-gov")

    def test_다른_회사로_드러난_값은_지우고_이유를_남긴다(self):
        self.lookup.return_value = Lookup(reason="NO_EVIDENCE", withdrawn=True)

        _, metrics, _ = self.run_source()

        self.withdraw.assert_called_with("dsn", 1, "NPS", "NO_EVIDENCE")
        self.no_match.assert_not_called()
        self.assertEqual(metrics["no_match"], {"NO_EVIDENCE": 2})

    def test_드러난_값으로_모은_출처도_먼저_지운다(self):
        self.targets.return_value = [target("가")]
        self.lookup.return_value = Lookup(
            reason="NO_EVIDENCE", withdrawn=True, also_withdrawn=("ESTIMATE", "FSC")
        )

        _, metrics, _ = self.run_source()

        # 중간에 멈춰도 다음 회차에 다시 대조하게 자기 출처를 마지막에 지움
        self.assertEqual(
            [call.args[2] for call in self.withdraw.call_args_list],
            ["ESTIMATE", "FSC", "NPS"],
        )
        self.assertEqual(metrics["no_match"], {"NO_EVIDENCE": 1})

    def test_버린_고른_사업장은_자기_값을_저장한_뒤에_지운다(self):
        self.targets.return_value = [target("가")]
        self.lookup.return_value = Lookup(
            {"months": {}}, also_withdrawn=("VENTURE",), rejects_chosen=True
        )

        self.run_source()

        # 고른 사업장을 먼저 지우면 중간에 멈췄을 때 잘못 저장한 값을 다시 대조하지 못함
        self.assertEqual(
            [call.args[2] for call in self.withdraw.call_args_list],
            ["VENTURE", "CHOSEN"],
        )
        self.save.assert_called_once()

    def test_앞_회차가_멈춰_있었으면_알린다(self):
        self.start.return_value = StartedRun(5, True, 0)

        status, _, found = self.run_source()

        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["RUN_INTERRUPTED"]))

    def test_읽을_회사가_없으면_기록하지_않는다(self):
        self.targets.return_value = []

        gov_runner.run_gov_source(self.source)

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
                    Lookup({"months": {}}),
                ]
                with self.assertLogs("crawl.gov_runner", level="WARNING"):
                    status, metrics, found = self.run_source()
                self.assertEqual((metrics["saved"], metrics["failed"]), (1, 1))
                self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_이미_알린_회사의_반복_실패는_다시_알리지_않는다(self):
        self.fail_target.return_value = 4
        self.lookup.side_effect = [
            GovApiError("HTTP 500"),
            Lookup({"months": {}}),
        ]

        with self.assertLogs("crawl.gov_runner", level="WARNING"):
            _, metrics, found = self.run_source()

        self.assertEqual((metrics["failed_again"], found), (1, []))

    def test_키나_한도_문제면_남은_회사를_부르지_않는다(self):
        self.lookup.side_effect = GovApiStoppedError("reason 22")

        with self.assertLogs("crawl.gov_runner", level="ERROR") as logs:
            status, _, found = self.run_source()

        self.assertEqual(self.lookup.call_count, 1)
        self.assertEqual(vars(logs.records[0])["source"], "NPS")
        self.fail_target.assert_not_called()
        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_FAILED"]))

    def test_한_회사의_항목만_빠지면_그_회사만_실패하고_계속_읽는다(self):
        self.lookup.side_effect = [
            GovSchemaChangedError("missing: adptDt"),
            Lookup({"months": {}}),
        ]

        with self.assertLogs("crawl.gov_runner", level="WARNING"):
            status, metrics, found = self.run_source()

        self.fail_target.assert_called_once()
        self.assertEqual(metrics["saved"], 1)
        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_새_달이_없으면_저장_성공으로_세지_않는다(self):
        self.lookup.return_value = Lookup({"months": {}}, unchanged=True)

        _, metrics, _ = self.run_source()

        self.assertEqual((metrics["saved"], metrics["unchanged"]), (0, 2))

    def test_구조가_바뀌면_멈추고_따로_알린다(self):
        self.targets.return_value = [target(str(n)) for n in range(9)]
        self.lookup.side_effect = GovSchemaChangedError("missing: jnngpCnt")

        with self.assertLogs("crawl.gov_runner", level="WARNING"):
            status, _, found = self.run_source()

        self.assertEqual(self.lookup.call_count, 3)

        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_SCHEMA_CHANGED"]))

    def test_이름_없음이_먼저_나오거나_읽을_회사가_적어도_구조_변경을_알린다(self):
        changed = GovSchemaChangedError("missing: jnngpCnt")
        no_match = Lookup(reason="NAME_NOT_FOUND")
        for results, calls in (([no_match] + [changed] * 8, 4), ([changed] * 2, 2)):
            with self.subTest(calls):
                self.lookup.reset_mock()
                self.targets.return_value = [
                    target(str(n)) for n in range(len(results))
                ]
                self.lookup.side_effect = results

                with self.assertLogs("crawl.gov_runner", level="WARNING"):
                    status, _, found = self.run_source()

                self.assertEqual(self.lookup.call_count, calls)
                self.assertEqual(
                    (status, found), (RunStatus.FAILED, ["NPS_SCHEMA_CHANGED"])
                )

    def test_확인_못_한_회사가_더_많으면_한_회사의_문제로_본다(self):
        self.targets.return_value = [target(str(n)) for n in range(3)]
        self.lookup.side_effect = [
            GovSchemaChangedError("missing: adptDt"),
            Lookup(reason="NAME_NOT_FOUND"),
            Lookup(reason="NO_EVIDENCE"),
        ]

        with self.assertLogs("crawl.gov_runner", level="WARNING"):
            status, _, found = self.run_source()

        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_자료가_없는_회사가_많아도_구조_변경을_알린다(self):
        self.source = replace(self.source, absent_reasons=frozenset({"NO_REPORT"}))
        self.targets.return_value = [target(str(n)) for n in range(7)]
        self.fail_target.return_value = 4
        self.lookup.side_effect = [Lookup(reason="NO_REPORT")] * 4 + [
            GovSchemaChangedError("missing: sm")
        ] * 3

        with self.assertLogs("crawl.gov_runner", level="WARNING"):
            status, _, found = self.run_source()

        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_SCHEMA_CHANGED"]))

    def test_자료가_없는_회사_사이에서_한_곳만_항목이_빠지면_그_회사의_문제로_본다(
        self,
    ):
        self.source = replace(self.source, absent_reasons=frozenset({"NO_REPORT"}))
        self.targets.return_value = [target(str(n)) for n in range(5)]
        self.lookup.side_effect = [Lookup(reason="NO_REPORT")] * 4 + [
            GovSchemaChangedError("missing: sm")
        ]

        with self.assertLogs("crawl.gov_runner", level="WARNING"):
            status, _, found = self.run_source()

        self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_다른_실패가_더_많으면_구조_변경이_아니라_조회_실패로_알린다(self):
        changed = GovSchemaChangedError("missing: adptDt")
        for other in (GovApiError("HTTP 500"), ValueError("x"), psycopg.DataError("x")):
            with self.subTest(type(other).__name__):
                self.targets.return_value = [target(str(n)) for n in range(4)]
                self.lookup.side_effect = [other, other, other, changed]

                with self.assertLogs("crawl.gov_runner", level="WARNING"):
                    status, _, found = self.run_source()

                self.assertEqual((status, found), (RunStatus.SUCCEEDED, ["NPS_FAILED"]))

    def test_키가_없으면_조용히_넘어가지_않는다(self):
        del os.environ["DATA_GO_KR_KEY"]

        with self.assertLogs("crawl.gov_runner", level="ERROR"):
            status, _, found = self.run_source()

        self.lookup.assert_not_called()
        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_FAILED"]))

    def test_키를_쓰지_않는_출처는_키_없이_읽는다(self):
        del os.environ["DATA_GO_KR_KEY"]
        self.source = replace(self.source, key_name=None)

        status, metrics, found = self.run_source()

        self.assertEqual(metrics["saved"], 2)
        self.assertEqual((status, found), (RunStatus.SUCCEEDED, []))

    def test_DB_연결이_끊기면_종류만_남기고_멈춘다(self):
        self.save.side_effect = psycopg.OperationalError("password=s3cret")

        with self.assertLogs("crawl.gov_runner", level="ERROR") as logs:
            status, metrics, found = self.run_source()

        self.assertNotIn("s3cret", "".join(logs.output) + str(metrics))
        self.assertEqual((status, found), (RunStatus.FAILED, ["NPS_FAILED"]))


class JudgeTest(unittest.TestCase):
    def types(self, result):
        judgement = judge_gov(source(), result)
        return [incident.type for incident in judgement.found], judgement.healthy

    def test_열_곳_이상_찾아도_하나도_확인하지_못하면_알린다(self):
        found, _ = self.types(
            GovResult(no_match={"NO_EVIDENCE": 6, "NAME_NOT_FOUND": 4})
        )
        self.assertEqual(found, ["NPS_MATCH_LOW"])

        found, healthy = self.types(GovResult(no_match={"NO_EVIDENCE": 9}))
        self.assertEqual(found, [])
        self.assertNotIn("NPS_MATCH_LOW", healthy)

    def test_다시_찾아_또_못_찾은_회사는_확인_실패_판정에서_뺀다(self):
        found, _ = self.types(
            GovResult(no_match={"NO_EVIDENCE": 10}, still_unmatched=10)
        )

        self.assertEqual(found, [])

    def test_한_곳이라도_저장하면_장애를_푼다(self):
        found, healthy = self.types(GovResult(saved=1, no_match={"NO_EVIDENCE": 10}))

        self.assertEqual(found, [])
        self.assertEqual(
            healthy,
            ["NPS_FAILED", "NPS_SCHEMA_CHANGED", "NPS_MATCH_LOW", "RUN_INTERRUPTED"],
        )

    def test_새_값이_없어도_끝까지_읽었으면_조회_실패만_푼다(self):
        found, healthy = self.types(
            GovResult(unchanged=1, no_match={"NO_EVIDENCE": 10})
        )

        self.assertEqual(found, ["NPS_MATCH_LOW"])
        self.assertEqual(healthy, ["NPS_FAILED", "RUN_INTERRUPTED"])

    def test_자료가_없는_것이_정상인_출처는_확인_실패로_세지_않는다(self):
        dart = GOV_SOURCES[2]

        judgement = judge_gov(dart, GovResult(no_match={"NO_REPORT": 20}))
        self.assertEqual(judgement.found, [])
        self.assertEqual(judgement.healthy, ["DART_FAILED", "RUN_INTERRUPTED"])

        # 번호가 없는 회사는 부르지 않으므로 조회가 된다는 근거가 아님
        judgement = judge_gov(dart, GovResult(no_match={"NO_DART_NUMBER": 20}))
        self.assertEqual((judgement.found, judgement.healthy), ([], []))

        # 보고서 있는 회사가 계속 실패하는 동안에는 조회 실패만 풀지 않음
        judgement = judge_gov(
            dart, GovResult(no_match={"NO_REPORT": 20}, failed_again=1)
        )
        self.assertEqual(
            (judgement.found, judgement.healthy), ([], ["RUN_INTERRUPTED"])
        )

        judgement = judge_gov(
            dart, GovResult(no_match={"NO_REPORT": 5, "NO_EVIDENCE": 10})
        )
        self.assertEqual([item.type for item in judgement.found], ["DART_MATCH_LOW"])

    def test_벤처명단에_없는_회사는_장애가_아니다(self):
        venture = GOV_SOURCES[3]

        judgement = judge_gov(venture, GovResult(no_match={"NOT_LISTED": 20}))
        self.assertEqual(judgement.found, [])
        # 파일 하나를 끝까지 읽었으므로 구조도 그대로라는 근거
        healthy = ["VENTURE_FAILED", "VENTURE_SCHEMA_CHANGED", "RUN_INTERRUPTED"]
        self.assertEqual(judgement.healthy, healthy)
        judgement = judge_gov(venture, GovResult(unchanged=1))
        self.assertEqual(judgement.healthy, healthy)
        judgement = judge_gov(venture, GovResult(stopped="HTTP 500"))
        self.assertEqual(judgement.healthy, [])

        judgement = judge_gov(venture, GovResult(no_match={"NO_EVIDENCE": 10}))
        self.assertEqual([item.type for item in judgement.found], ["VENTURE_MATCH_LOW"])


class SourcesTest(unittest.TestCase):
    def test_출처마다_실행_기록과_장애_이름이_다르고_앞에서_모은_값을_쓴다(self):
        self.assertEqual(
            [(item.code, item.basis) for item in GOV_SOURCES],
            [
                ("NPS", "WANTED"),
                ("FSC", "NPS"),
                ("DART", "FSC"),
                ("VENTURE", "WANTED"),
            ],
        )
        self.assertEqual(len({item.job_name for item in GOV_SOURCES}), len(GOV_SOURCES))
        judgement = judge_gov(GOV_SOURCES[1], GovResult(stopped="code 22"))
        self.assertEqual(
            (judgement.found[0].type, judgement.found[0].message),
            ("FSC_FAILED", "금융위 조회가 멈췄어요: code 22"),
        )


if __name__ == "__main__":
    unittest.main()
