# tests/crawl_tests/test_run_report.py

import json
import unittest

from crawl.company_runner import CompanyResult
from crawl.detail_runner import DetailResult
from crawl.recheck_runner import RecheckResult
from crawl.run_report import RunReport, RunStatus, judge


def _report(**changes):
    report = RunReport(status=RunStatus.SUCCEEDED, lists_done=True)
    report.add_list("dev", 40, 0)
    report.details = DetailResult(saved=6)
    for name, value in changes.items():
        setattr(report, name, value)
    return report


class RunReportTest(unittest.TestCase):
    def found(self, report):
        return {incident.type for incident in judge(report).found}

    def test_정상_수집이면_장애가_없고_모든_종류를_정상으로_판정한다(self):
        result = judge(_report())

        self.assertEqual(result.found, [])
        self.assertEqual(
            set(result.healthy),
            {
                "BLOCKED",
                "RUN_ERROR",
                "RUN_INTERRUPTED",
                "LIST_EMPTY",
                "CARD_UNREADABLE",
                "DETAIL_FAILED",
                "SCHEMA_CHANGED",
                "DETAIL_FIELD_EMPTY",
                "LIST_INCOMPLETE",
                "DETAIL_GONE",
            },
        )

    def test_회사를_못_읽거나_모두에서_항목이_사라지면_장애다(self):
        cases = (
            (CompanyResult(saved=5), set()),
            (CompanyResult(saved=5, gone=1), set()),
            (CompanyResult(saved=5, failed=1), {"COMPANY_FAILED"}),
            (
                CompanyResult(saved=5, missing_keys={"sales": 5}),
                {"COMPANY_SCHEMA_CHANGED"},
            ),
            (CompanyResult(saved=5, missing_keys={"sales": 4}), set()),
            (CompanyResult(saved=4, missing_keys={"sales": 4}), set()),
            (CompanyResult(saved=1, failed_again=1), set()),
            (CompanyResult(error_type="Error"), {"COMPANY_FAILED"}),
            (CompanyResult(gone=3), {"COMPANY_GONE"}),
            (CompanyResult(gone=2), set()),
            (CompanyResult(saved=1, gone=3), set()),
        )
        for companies, expected in cases:
            with self.subTest(companies=companies):
                self.assertEqual(self.found(_report(companies=companies)), expected)

    def test_다시_읽기에_실패하거나_모르는_상태가_나오면_장애다(self):
        cases = (
            (RecheckResult(checked=3, gone=1), set()),
            (RecheckResult(checked=3, failed=1), {"RECHECK_FAILED"}),
            (RecheckResult(error_type="Error"), {"RECHECK_FAILED"}),
            (RecheckResult(gone=3, gone_unjudged=3), {"RECHECK_FAILED"}),
            (RecheckResult(gone=2, gone_unjudged=2), set()),
            (
                RecheckResult(checked=1, unknown_statuses={"paused"}),
                {"POSTING_STATUS_UNKNOWN"},
            ),
        )
        for rechecks, expected in cases:
            with self.subTest(rechecks=rechecks):
                self.assertEqual(self.found(_report(rechecks=rechecks)), expected)

    def test_모르는_상태_장애는_다른_공고가_정상이어도_저절로_닫히지_않는다(self):
        result = judge(_report(rechecks=RecheckResult(checked=10)))

        self.assertIn("RECHECK_FAILED", result.healthy)
        self.assertNotIn("POSTING_STATUS_UNKNOWN", result.healthy)

    def test_회사만_읽은_회차도_차단이_풀린_것으로_본다(self):
        result = judge(
            _report(
                lists_done=False,
                lists={},
                details=DetailResult(),
                companies=CompanyResult(saved=5),
            )
        )

        self.assertEqual(
            set(result.healthy),
            {
                "BLOCKED",
                "RUN_INTERRUPTED",
                "COMPANY_FAILED",
                "COMPANY_SCHEMA_CHANGED",
                "COMPANY_GONE",
            },
        )

    def test_본문만_읽은_회차는_목록에서_난_장애를_해결로_보지_않는다(self):
        result = judge(_report(lists_done=False, lists={}))

        self.assertEqual(result.found, [])
        self.assertEqual(
            set(result.healthy),
            {
                "BLOCKED",
                "RUN_INTERRUPTED",
                "DETAIL_FAILED",
                "SCHEMA_CHANGED",
                "DETAIL_FIELD_EMPTY",
            },
        )

    def test_원티드를_읽지_않은_회차는_차단을_해결로_보지_않는다(self):
        result = judge(_report(lists_done=False, lists={}, details=DetailResult()))

        self.assertEqual(result.healthy, ["RUN_INTERRUPTED"])

    def test_목록이_비거나_카드를_못_읽으면_장애다(self):
        report = _report()
        report.add_empty_list("ax")
        report.add_list("po", 10, 3)

        self.assertEqual(self.found(report), {"LIST_EMPTY", "CARD_UNREADABLE"})

    def test_상세가_실패하거나_원티드_항목이_바뀌면_장애다(self):
        details = DetailResult(saved=1, failed=2, removed_keys={"career"})

        self.assertEqual(
            self.found(_report(details=details)), {"DETAIL_FAILED", "SCHEMA_CHANGED"}
        )

    def test_내려간_공고는_장애가_아니다(self):
        self.assertEqual(self.found(_report(details=DetailResult(gone=3))), set())

    def test_목록에_있던_공고가_읽은_공고만큼_404면_장애다(self):
        cases = ((0, 1, True), (3, 3, True), (3, 2, False), (0, 0, False))
        for saved, listed, broken in cases:
            with self.subTest(saved=saved, listed=listed):
                details = DetailResult(saved=saved, gone=5, gone_listed=listed)
                found = self.found(_report(details=details))
                self.assertEqual(found, {"DETAIL_GONE"} if broken else set())

    def test_다섯_건_이상에서_경력이나_지역이_전부_비면_장애다(self):
        empty = DetailResult(saved=5, without_career=5)
        few = DetailResult(saved=4, without_career=4)
        some = DetailResult(saved=5, without_location=4)

        self.assertEqual(self.found(_report(details=empty)), {"DETAIL_FIELD_EMPTY"})
        self.assertEqual(self.found(_report(details=few)), set())
        self.assertEqual(self.found(_report(details=some)), set())

    def test_상세를_하나도_안_봤으면_상세_장애를_정상으로_판정하지_않는다(self):
        healthy = judge(_report(details=DetailResult())).healthy

        for kind in (
            "DETAIL_FAILED",
            "DETAIL_GONE",
            "SCHEMA_CHANGED",
            "DETAIL_FIELD_EMPTY",
        ):
            self.assertNotIn(kind, healthy)

    def test_차단되면_나머지는_판정하지_않는다(self):
        report = RunReport(status=RunStatus.BLOCKED, block_reason="403 https://x")
        result = judge(report)

        self.assertEqual([i.type for i in result.found], ["BLOCKED"])
        self.assertIn("403 https://x", result.found[0].message)
        self.assertEqual(result.healthy, ["RUN_INTERRUPTED"])

    def test_실행_오류는_예외_종류만_남긴다(self):
        report = RunReport(status=RunStatus.FAILED, error_type="OperationalError")
        result = judge(report)

        self.assertEqual([i.type for i in result.found], ["RUN_ERROR"])
        self.assertIn("OperationalError", result.found[0].message)
        self.assertNotIn("BLOCKED", result.healthy)

    def test_끊긴_이전_실행을_알린다(self):
        self.assertEqual(self.found(_report(interrupted=True)), {"RUN_INTERRUPTED"})

    def test_기록은_JSON_으로_저장할_수_있다(self):
        details = DetailResult(
            saved=1, added_keys={"b", "a"}, failures={"TimeoutError": 1}
        )

        metrics = json.loads(json.dumps(_report(details=details).metrics()))

        self.assertEqual(metrics["lists"], {"dev": {"candidates": 40, "skipped": 0}})
        self.assertEqual(metrics["details"]["added_keys"], ["a", "b"])


if __name__ == "__main__":
    unittest.main()
