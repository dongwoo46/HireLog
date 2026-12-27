# tests/crawl_tests/test_salary_estimate.py

import unittest

from crawl.nps_client import NpsMonth
from crawl.salary_estimate import estimate_salary


class EstimateSalaryTest(unittest.TestCase):
    def test_가장_최근_달로_계산하고_근거를_남긴다(self):
        months = {
            "202610": NpsMonth(70, 26_975_180, 6, 2),
            "202611": NpsMonth(70, 26_961_980, 2, 2),
        }

        # 26,961,980 / 70 / 9.5% * 12
        self.assertEqual(
            estimate_salary(months),
            {
                "salary": 48_653_196,
                "month": "202611",
                "employees": 70,
                "amount": 26_961_980,
                "rate_permille": 95,
            },
        )

    def test_보험료율은_해마다_다르다(self):
        cases = (("202512", 90), ("202601", 95), ("202701", 100), ("203312", 130))
        for month, rate in cases:
            with self.subTest(month):
                estimate = estimate_salary({month: NpsMonth(10, 1_000_000, 0, 0)})
                self.assertEqual((estimate or {}).get("rate_permille"), rate)

    def test_보험료율을_모르는_해나_계산할_값이_없으면_없음이다(self):
        self.assertIsNone(estimate_salary({"203401": NpsMonth(10, 1_000_000, 0, 0)}))
        self.assertIsNone(estimate_salary({"202611": NpsMonth(0, 0, 0, 0)}))
        self.assertIsNone(estimate_salary({}))


if __name__ == "__main__":
    unittest.main()
