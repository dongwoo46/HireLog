# tests/recommend_tests/test_start_score.py

import math
import unittest
from typing import Any

import numpy as np
from recommend_tests.score_samples import (
    LIKED,
    OTHER_WORK,
    line,
    make_member,
    make_posting,
)

from recommend.ranking import group_rank, mean_known, remove_length_effect
from recommend.salary_model import SalaryModel
from recommend.score_input import DEVELOPMENT, PLANNING
from recommend.start_score import (
    CULTURE_TOPICS,
    GROWTH_TOPICS,
    ROLE_TOPICS,
    SCALE_TOPICS,
    score_postings,
)

YEAR = 2026
WON_1B = 1_000_000_000


def scores_of(postings, name, member=None, salary=None) -> Any:
    results = score_postings(postings, member or make_member(), salary, YEAR)
    return [result.scores.get(name) for result in results]


def evidence_of(postings, name, member=None, salary=None):
    results = score_postings(postings, member or make_member(), salary, YEAR)
    return [result.evidence.get(name, {}) for result in results]


class RankingTest(unittest.TestCase):
    def test_직군마다_따로_순위를_매기고_모르는_값은_빼_둔다(self):
        ranks = group_rank(np.array([1, 5, np.nan, 9, 100, 200]), list("aaaabb"))

        np.testing.assert_allclose(ranks, [0, 0.5, np.nan, 1, 0, 1])

    def test_같은_값은_같은_순위이고_모두_같으면_모름이다(self):
        np.testing.assert_allclose(
            group_rank(np.array([1.0, 2, 2, 3]), list("aaaa")), [0, 0.5, 0.5, 1]
        )
        self.assertTrue(np.isnan(group_rank(np.array([2.0, 2]), list("aa"))).all())
        self.assertTrue(np.isnan(group_rank(np.array([2.0]), ["a"])).all())

    def test_아는_값끼리만_평균을_낸다(self):
        nan = np.nan
        np.testing.assert_allclose(
            mean_known([np.array([1.0, nan, nan]), np.array([0.0, 0.5, nan])]),
            [0.5, 0.5, nan],
        )

    def test_글_길이로_설명되는_몫을_뺀다(self):
        random = np.random.default_rng(1)
        lines = random.integers(3, 30, 300)
        characters = lines * random.integers(20, 60, 300)
        content = random.normal(0, 1, 300)
        fair = remove_length_effect(
            (content + np.log(characters))[:, None], lines, characters
        )[:, 0]

        self.assertLess(abs(np.corrcoef(fair, np.log(characters))[0, 1]), 0.05)
        self.assertGreater(np.corrcoef(fair, content)[0, 1], 0.95)


class TextCategoryTest(unittest.TestCase):
    def test_부족한_주제를_다루는_공고가_성장에서_앞선다(self):
        postings = [make_posting(number) for number in range(20)]
        postings.append(
            make_posting(90, [line("CONSISTENCY"), line("CONSISTENCY", seed=1)])
        )
        postings.append(
            make_posting(91, [line("DEPLOYMENT"), line("DEPLOYMENT", seed=1)])
        )

        scores = scores_of(postings, "GROWTH")

        self.assertGreater(scores[20], 0.9)
        self.assertGreater(scores[20], scores[21])
        self.assertEqual(
            evidence_of(postings, "GROWTH")[20]["topics"][0], "CONSISTENCY"
        )

    def test_업무_글을_두_배로_늘려도_성장_점수가_오르지_않는다(self):
        postings = [
            make_posting(
                number,
                [line(OTHER_WORK, seed=number * 40 + n) for n in range(2 + number % 9)],
            )
            for number in range(40)
        ]
        lines = [line("CONSISTENCY", OTHER_WORK), line(OTHER_WORK, seed=5)]
        once = make_posting(90, lines)
        twice = make_posting(90, lines * 2)

        before = scores_of([*postings, once], "GROWTH")[-1]
        after = scores_of([*postings, twice], "GROWTH")[-1]

        self.assertLessEqual(after, before)

    def test_주제_하나는_카테고리_하나에만_쓴다(self):
        used = [*GROWTH_TOPICS, *SCALE_TOPICS, *ROLE_TOPICS, *CULTURE_TOPICS]
        self.assertEqual(len(used), len(set(used)))

        plain = [make_posting(number) for number in range(20)]
        large = make_posting(
            90, [line("SCALE_CONCURRENCY"), line("SCALE_CONCURRENCY", seed=1)]
        )
        member = make_member(growth_need={"SCALE_CONCURRENCY": 1.0, "CONSISTENCY": 0.5})

        self.assertGreater(scores_of([*plain, large], "SCALE", member)[-1], 0.8)
        self.assertNotIn(
            "SCALE_CONCURRENCY", str(evidence_of([*plain, large], "GROWTH", member))
        )

    def test_관심_공고와_업무가_닮은_공고가_방향성에서_앞선다(self):
        postings = [make_posting(number) for number in range(10)]
        liked = make_posting(90, [line(LIKED), line(LIKED, seed=3)])

        self.assertEqual(scores_of([*postings, liked], "DIRECTION")[-1], 1.0)

    def test_적힌_이용자가_많으면_규모가_오르고_안_적혀도_모름이_아니다(self):
        rows = [line(OTHER_WORK), line(seed=1)]
        small = make_posting(1, rows, text="사용자 1만 명")
        large = make_posting(2, rows, text="사용자 500만 명")
        rest = [make_posting(number) for number in range(3, 20)]

        scores = scores_of([small, large, *rest], "SCALE")

        self.assertGreater(scores[1], scores[0])
        self.assertNotIn(None, scores)

    def test_근무_방식과_문화는_적힌_공고만_가운데보다_높게_매긴다(self):
        postings = [
            make_posting(1),
            make_posting(2, text="유연근무"),
            make_posting(3, text="재택근무, 유연근무, 코드 리뷰"),
        ]

        self.assertEqual(scores_of(postings, "WORK_STYLE"), [None, 0.75, 1.0])
        plain, _, reviewed = scores_of(postings, "CULTURE")
        self.assertIsNone(plain)
        self.assertGreater(reviewed, 0.5)

    def test_기술은_내_기술과_관심_공고에_자주_나온_기술을_함께_본다(self):
        member = make_member(interest_skills={"kafka": 1.0, "redis": 0.2})
        postings = [
            make_posting(
                1,
                tech_stack=["kotlin", "kafka"],
                judgement={"matchedSkills": ["kotlin"]},
            ),
            make_posting(
                2, tech_stack=["kotlin", "php"], judgement={"matchedSkills": ["kotlin"]}
            ),
            make_posting(3, tech_stack=["php"]),
            make_posting(4),
        ]

        self.assertEqual(scores_of(postings, "TECH", member), [1.0, 0.5, 0.0, None])
        self.assertEqual(
            evidence_of(postings, "TECH", member)[0],
            {"matched": 1, "total": 2, "wantedSkills": ["kafka"]},
        )


class CompanyCategoryTest(unittest.TestCase):
    def test_회사_값이_없으면_0점이_아니라_모름이다(self):
        postings = [
            make_posting(1),
            make_posting(
                2,
                company={
                    "companyId": 1,
                    "employees": 50,
                    "sales": WON_1B,
                    "foundedYear": 2020,
                },
            ),
            make_posting(
                3,
                company={
                    "companyId": 2,
                    "employees": 900,
                    "sales": 90 * WON_1B,
                    "foundedYear": 2001,
                },
            ),
        ]

        for name in ("FAME", "STABILITY"):
            self.assertEqual(scores_of(postings, name), [None, 0.0, 1.0])
        for name in ("PAY", "COMPANY_GROWTH", "DOMAIN"):
            self.assertEqual(scores_of(postings, name), [None, None, None])

    def test_도메인은_고른_것과_피하는_것과_관심_회사로_매긴다(self):
        def company(number, domain, wanted=None):
            return make_posting(
                number,
                company={"companyId": number, "domain": domain},
                judgement={"wantedDomain": wanted},
            )

        postings = [
            company(1, "FINTECH", True),
            company(2, "GAME", False),
            company(3, "SECURITY"),
            company(4, "EDTECH"),
            company(5, None),
        ]

        self.assertEqual(scores_of(postings, "DOMAIN"), [1.0, 0.0, 0.5, 0.5, None])
        liked = scores_of(postings, "DOMAIN", make_member(interested_companies={4}))
        self.assertGreater(liked[3], liked[2])

    def test_원하는_도메인만_골라도_다른_도메인과_가린다(self):
        postings = [
            make_posting(
                1,
                company={"companyId": 1, "domain": "FINTECH"},
                judgement={"wantedDomain": True},
            ),
            make_posting(2, company={"companyId": 2, "domain": "GAME"}),
        ]

        self.assertEqual(scores_of(postings, "DOMAIN"), [1.0, 0.0])

    def test_연봉은_실제_값을_쓰고_없으면_모델의_예상을_쓴다(self):
        model = SalaryModel(
            domains=[],
            year=YEAR,
            centers=[0.0] * 10,
            scales=[1.0] * 10,
            coefficients=[0, 0, 0.1, 0, 0, 0, 0, 0, 0, 0],
            intercept=17.5,
            low=-0.1,
            high=0.1,
        )
        postings = [
            make_posting(
                1,
                company={"companyId": 1, "averageSalary": 90_000_000, "employees": 10},
            ),
            make_posting(2, company={"companyId": 2, "employees": 1000}),
            make_posting(3, company={"companyId": 3, "domain": "GAME"}),
            make_posting(4, company={"companyId": 4, "averageSalary": 40_000_000}),
        ]

        self.assertEqual(
            scores_of(postings, "PAY", salary=model), [1.0, 0.5, None, 0.0]
        )
        actual, expected, *_ = evidence_of(postings, "PAY", salary=model)
        self.assertEqual(actual, {"actual": 90_000_000})
        self.assertLess(expected["low"], expected["high"])
        # 모델이 없으면 실제 값이 있는 회사끼리만 비교
        self.assertEqual(scores_of(postings, "PAY"), [1.0, None, None, 0.0])

    def test_연봉이_지금보다_높은지_낮은지_함께_알린다(self):
        model = SalaryModel(
            domains=[],
            year=YEAR,
            centers=[0.0] * 10,
            scales=[1.0] * 10,
            coefficients=[0] * 10,
            intercept=math.log(60_000_000),
            low=-0.1,
            high=0.1,
        )

        def versus(base, **company):
            postings = [
                make_posting(
                    1, company={"companyId": 1, **company}, basis={"baseSalary": base}
                ),
                make_posting(2, company={"companyId": 2, "averageSalary": 1}),
            ]
            return evidence_of(postings, "PAY", salary=model)[0].get("versusNow")

        self.assertEqual(versus(50_000_000, averageSalary=60_000_000), "HIGHER")
        self.assertEqual(versus(70_000_000, averageSalary=60_000_000), "LOWER")
        self.assertEqual(versus(50_000_000, employees=10), "HIGHER")
        self.assertEqual(versus(80_000_000, employees=10), "LOWER")
        # 예상 범위 안이면 어느 쪽인지 말할 수 없음
        self.assertEqual(versus(61_000_000, employees=10), "SIMILAR")
        self.assertIsNone(versus(None, averageSalary=60_000_000))

    def test_요구_연차는_점수에서만_자르고_근거에는_그대로_보인다(self):
        company = {"companyId": 1, "averageSalary": 60_000_000}
        postings = [
            make_posting(1, company=company, judgement={"yearsGap": -7}),
            make_posting(2, company=company),
        ]

        self.assertEqual(evidence_of(postings, "PAY")[0]["yearsAbove"], 7)

    def test_회사의_도메인을_몰라도_공고에_적힌_도메인을_근거로_쓴다(self):
        postings = [
            make_posting(
                1, judgement={"wantedDomain": True}, basis={"domain": "FINTECH"}
            ),
            make_posting(2, company={"companyId": 2, "domain": "GAME"}),
        ]

        self.assertEqual(
            evidence_of(postings, "DOMAIN")[0], {"domain": "FINTECH", "wanted": True}
        )

    def test_같은_회사면_요구_연차가_높고_성과급이_있는_공고의_연봉이_앞선다(self):
        company = {"companyId": 1, "averageSalary": 60_000_000}
        postings = [
            make_posting(1, company=company),
            make_posting(2, company=company, text="성과급"),
            make_posting(3, company=company, judgement={"yearsGap": -3}),
            make_posting(4, company=company, judgement={"yearsGap": 2}),
        ]

        plain, bonus, senior, junior = scores_of(postings, "PAY")

        self.assertGreater(senior, bonus)
        self.assertGreater(bonus, plain)
        self.assertEqual(plain, junior)


class GroupTest(unittest.TestCase):
    def test_개발과_기획에서_각각_1등이_나온다(self):
        groups = [DEVELOPMENT, PLANNING] * 15
        postings = [
            make_posting(number, group=group) for number, group in enumerate(groups)
        ]

        scores = scores_of(postings, "DIRECTION")

        best = {
            group for score, group in zip(scores, groups, strict=True) if score == 1
        }
        self.assertEqual(best, {DEVELOPMENT, PLANNING})

    def test_공고가_없으면_빈_목록이다(self):
        self.assertEqual(score_postings([], make_member(), None, YEAR), [])


if __name__ == "__main__":
    unittest.main()
