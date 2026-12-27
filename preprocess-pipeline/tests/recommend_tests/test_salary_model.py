# tests/recommend_tests/test_salary_model.py
#
# 회사 값은 모두 지어낸 숫자

import json
import math
import unittest
from typing import Any, Dict, List
from unittest import mock

import numpy as np

from recommend import salary_model
from recommend.salary_model import MIN_COMPANIES, SalaryModel, train_salary

YEAR = 2026
CAP = 79_000_000


def train(companies) -> Any:
    return train_salary(companies, YEAR)


def make_companies(count, seed=0, size_effect=0.12) -> List[Dict[str, Any]]:
    """큰 회사일수록 연봉이 높고, 국민연금 추정값은 상한에서 멈춘 회사들"""
    random = np.random.default_rng(seed)
    companies = []
    for number in range(count):
        employees = round(math.exp(random.uniform(3, 8)))
        salary = 40_000_000 * math.exp(size_effect * (math.log(employees) - 3))
        salary *= math.exp(random.normal(0, 0.05))
        companies.append(
            {
                "companyId": number,
                "domain": "FINTECH" if number % 2 else "GAME",
                "employees": employees,
                "sales": employees * 200_000_000,
                "averageSalary": round(salary),
                "estimatedSalary": min(round(salary), CAP) if number % 3 else None,
                "foundedYear": 2010,
                "isVenture": None,
            }
        )
    return companies


class SalaryModelTest(unittest.TestCase):
    def test_회사가_모자라면_배우지_않는다(self):
        companies = make_companies(MIN_COMPANIES)
        self.assertIsNotNone(train_salary(companies, YEAR))
        companies[0]["averageSalary"] = None
        self.assertIsNone(train_salary(companies, YEAR))

    def test_규모로_연봉을_가리면_국민연금만_쓴_것보다_오차가_작다(self):
        trained = train(make_companies(120))

        self.assertTrue(trained.validation.is_better)
        small, large = (
            trained.model.predict(
                {"employees": employees, "sales": employees * 200_000_000}
            )
            for employees in (30, 2_000)
        )
        self.assertLess(small.expected, large.expected)
        self.assertLess(large.low, large.expected)
        self.assertLess(large.expected, large.high)

    def test_시험하는_회사는_학습에_들어가지_않는다(self):
        seen = []
        original = salary_model._fit

        def spy(rows, target):
            seen.append({round(value, 9) for value in target})
            return original(rows, target)

        companies = make_companies(60)
        with mock.patch.object(salary_model, "_fit", side_effect=spy):
            train_salary(companies, YEAR)

        every = {round(math.log(item["averageSalary"]), 9) for item in companies}
        # 나눠 시험하는 10번은 다섯 묶음을 한 번씩 빼고, 마지막 한 번만 모두로 학습
        held_out = [every - targets for targets in seen[:10]]
        self.assertEqual(set.union(*held_out[:5]), every)
        self.assertEqual(sum(map(len, held_out[:5])), len(every))
        self.assertEqual(seen[-1], every)

    def test_회사가_늘어도_검증_묶음과_예상_범위가_거의_그대로다(self):
        companies = make_companies(61)
        before = train(companies[:60]).model
        after = train(companies).model

        company = {"employees": 300, "sales": 60_000_000_000}
        low, _, high = before.predict(company)
        new_low, _, new_high = after.predict(company)
        self.assertLess(abs(new_low / low - 1), 0.03)
        self.assertLess(abs(new_high / high - 1), 0.03)

    def test_거의_모두_같은_열이_있어도_예상이_터지지_않는다(self):
        companies = make_companies(50)
        for company in companies[:3]:
            company["salesGrowthPercent"] = 10
        model = train(companies).model

        usual = model.predict({"employees": 100}).expected
        for growth in (60, -20):
            value = model.predict({"employees": 100, "salesGrowthPercent": growth})
            self.assertLess(abs(value.expected / usual - 1), 0.3)

    def test_말이_안_되는_연봉은_정답에서_뺀다(self):
        companies = make_companies(MIN_COMPANIES + 1)
        companies[0]["averageSalary"] = -1
        self.assertEqual(train(companies).validation.companies, MIN_COMPANIES)

    def test_저장한_계수로_같은_값을_낸다(self):
        company = {"employees": 300, "domain": "GAME"}
        model = train(make_companies(80)).model

        restored = SalaryModel(**json.loads(json.dumps(model._asdict())))

        self.assertEqual(restored.predict(company), model.predict(company))
        # 학습할 때 없던 도메인과 빈 회사도 예상값을 냄
        self.assertGreater(restored.predict({"domain": "SECURITY"}).expected, 0)


if __name__ == "__main__":
    unittest.main()
