# tests/recommend_tests/test_taste_model.py

import re
import unittest
from pathlib import Path

import numpy as np
from recommend_tests.taste_samples import (
    INDEX,
    NOW,
    WEIGHTS,
    make_space,
    observe,
    total,
)

from recommend.categories import CATEGORIES, COMPANY_CATEGORIES, DEFAULT_WEIGHTS
from recommend.taste_model import learn_taste

_KOTLIN = (
    Path(__file__).resolve().parents[3]
    / "hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/RecommendCategory.kt"
)


class TasteModelTest(unittest.TestCase):
    def setUp(self):
        self.space = make_space()

    def learn(self, observations, space=None, weights=None):
        return learn_taste(space or self.space, observations, weights or WEIGHTS, NOW)

    def moved(self, taste, category=None):
        change = np.abs(taste.scores - self.space.start)
        return change.sum(1) if category is None else change[:, INDEX[category]]

    def test_평점이_없으면_시작_점수_그대로다(self):
        taste = self.learn([])

        np.testing.assert_array_equal(taste.scores, self.space.start)
        self.assertEqual(set(taste.weight_shifts.values()), {0.0})

    def test_평점_한_건은_비슷한_공고만_움직인다(self):
        self.space = make_space(count=80, kinds=8)
        taste = self.learn([total(1, 5)])

        change = (taste.scores - self.space.start).sum(1)
        self.assertGreater(change[1:10].mean(), 0.02)
        self.assertLess(abs(change[10:]).mean(), change[1:10].mean() / 3)

    def test_낮은_평점은_비슷한_공고를_내린다(self):
        taste = self.learn([total(1, 1)])

        self.assertLess((taste.scores - self.space.start)[:20].sum(), 0)

    def test_항목_별점은_그_카테고리만_움직인다(self):
        taste = self.learn([observe(1, ("GROWTH",), 5)])

        self.assertGreater(self.moved(taste, "GROWTH")[:20].mean(), 0.02)
        for name in CATEGORIES:
            if name != "GROWTH":
                self.assertEqual(self.moved(taste, name).max(), 0)

    def test_회사_평가는_같은_회사의_회사_쪽_점수를_움직인다(self):
        space = make_space(companies=[7, 7, 8] + [None] * 37)
        taste = self.learn([observe(1, COMPANY_CATEGORIES, 5)], space)

        change = (taste.scores - space.start)[:, INDEX["FAME"]]
        self.assertGreater(change[1], 0.05)
        self.assertGreater(change[1], change[2] * 1.5)
        self.assertEqual(self.moved(taste, "DIRECTION").max(), 0)

    def test_모르는_카테고리는_직접_매긴_공고만_알게_된다(self):
        self.space.start[:3, INDEX["CULTURE"]] = np.nan
        taste = self.learn([observe(1, ("CULTURE",), 5), total(2, 5)])

        known = np.isfinite(taste.scores[:3, INDEX["CULTURE"]])
        self.assertEqual(known.tolist(), [True, False, False])
        self.assertGreater(taste.scores[0, INDEX["CULTURE"]], 0.5)

    def test_점수는_0과_1_사이다(self):
        self.space.start[:] = np.where(self.space.start > 0.5, 0.99, 0.01)
        ratings = [total(n, 5 if n % 2 else 1) for n in range(1, 30)]
        taste = self.learn(ratings)

        self.assertGreaterEqual(taste.scores.min(), 0)
        self.assertLessEqual(taste.scores.max(), 1)

    def test_오래된_평점은_덜_믿는다(self):
        fresh = self.learn([total(1, 5)])
        old = self.learn([total(1, 5, days_ago=360)])

        self.assertGreater(self.moved(fresh)[:20].sum(), self.moved(old)[:20].sum())

    def test_모르는_정도는_매긴_공고와_비슷할수록_작다(self):
        taste = self.learn([total(n, 4) for n in range(1, 8)])

        self.assertLess(
            taste.uncertainty[8:20].mean(), taste.uncertainty[20:].mean() - 0.05
        )

    def _pay_lover(self, count):
        """연봉 점수대로 별점을 매기는 사람"""
        pay = self.space.start[:, INDEX["PAY"]]
        stars = np.digitize(pay, np.quantile(pay, (0.2, 0.4, 0.6, 0.8))) + 1.0
        return [total(n, stars[n - 1]) for n in range(1, count + 1)]

    def test_비중은_평점_20건부터_배운다(self):
        self.space = make_space(count=80)
        self.assertEqual(self.learn(self._pay_lover(19)).weight_shifts["PAY"], 0)

        shifts = self.learn(self._pay_lover(60)).weight_shifts

        self.assertEqual(max(shifts, key=shifts.__getitem__), "PAY")
        self.assertGreater(shifts["PAY"], 0.05)

    def test_비중이_모두_사라지거나_음수가_되지_않는다(self):
        self.space = make_space(count=80)
        middle = self.space.start.mean(1)
        # 모든 점수와 정반대로 매기는 사람
        stars = 5.0 - np.digitize(middle, np.quantile(middle, (0.2, 0.4, 0.6, 0.8)))
        taste = self.learn([total(n, stars[n - 1]) for n in range(1, 81)])

        for name, shift in taste.weight_shifts.items():
            self.assertGreaterEqual(WEIGHTS[name] / 100 + shift, WEIGHTS[name] / 401)
        self.assertGreater(taste.slope, 0)

    def test_0으로_둔_비중은_배우지_않는다(self):
        self.space = make_space(count=80)
        taste = self.learn(self._pay_lover(60), weights={**WEIGHTS, "PAY": 0})

        self.assertEqual(taste.weight_shifts["PAY"], 0)

    def test_예상_별점은_종합에서_바로_나온다(self):
        taste = self.learn([total(n, 1 + n % 5) for n in range(1, 31)])
        share = {
            name: max(WEIGHTS[name] / 100 + taste.weight_shifts[name], 0)
            for name in CATEGORIES
        }
        whole = sum(share.values())
        middle = sum(
            share[name] / whole * (taste.scores[:, INDEX[name]] - 0.5)
            for name in CATEGORIES
        )

        np.testing.assert_allclose(
            taste.expected, taste.intercept + taste.slope * middle
        )

    def test_공고가_없으면_배우지_않는다(self):
        self.assertEqual(len(self.learn([], make_space(count=0)).scores), 0)

    def test_계산할_수_없는_공고의_평점은_건너뛴다(self):
        taste = self.learn([total(999, 5)])

        np.testing.assert_array_equal(taste.scores, self.space.start)

    def test_처음_비중은_서버와_같다(self):
        text = _KOTLIN.read_text(encoding="utf-8")
        numbers = dict(re.findall(r"const val (\w+) = (\d+)", text))
        weights = {
            name: int(numbers[level])
            for name, level in re.findall(r"^    ([A-Z_]+)\((\w+)\),", text, re.M)
        }

        self.assertEqual(weights, DEFAULT_WEIGHTS)
        self.assertEqual(tuple(weights), CATEGORIES)


if __name__ == "__main__":
    unittest.main()
