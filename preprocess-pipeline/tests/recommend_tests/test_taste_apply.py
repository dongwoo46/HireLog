# tests/recommend_tests/test_taste_apply.py

import unittest
from datetime import datetime, timedelta
from typing import Any
from unittest import mock

import numpy as np
from recommend_tests.score_samples import make_member, make_posting

from recommend import taste_apply
from recommend.categories import DEFAULT_WEIGHTS
from recommend.start_score import score_postings
from recommend.taste_apply import apply_taste
from recommend.taste_check import Accuracy, TasteCheck
from recommend.taste_repository import SavedTaste, TasteSource
from recommend.taste_signal import CompanyLevel, Rating, Signals

NOW = datetime(2026, 12, 27, 12, 0)


def rate(number, stars=5, **aspects):
    at = NOW - timedelta(days=number)
    return Rating(number, stars, aspects, {}, None, "DIRECT", at)


def check(is_better):
    accuracy = Accuracy(0.5, 0.4, 0.3)
    return TasteCheck(20, accuracy, accuracy, is_better, None)


class TasteApplyTest(unittest.TestCase):
    def setUp(self):
        self.postings = [
            make_posting(number, company={"companyId": number % 3})
            for number in range(1, 13)
        ]
        self.scores = score_postings(self.postings, make_member(), None, 2026)
        patcher = mock.patch.object(taste_apply, "check_taste", return_value=None)
        self.addCleanup(patcher.stop)
        self.check = patcher.start()

    def apply(self, ratings=(), levels=(), saved=None, mark="m1") -> Any:
        signals = Signals(list(ratings), [], [], list(levels))
        source = TasteSource(signals, dict(DEFAULT_WEIGHTS), mark, saved)
        return apply_taste(self.postings, self.scores, source, NOW)

    def saved(self, mark="m1", validation=None, at=NOW, ratings=1):
        return SavedTaste(
            mark, True, validation or {}, ratings, at - timedelta(hours=1)
        )

    def test_아무것도_매기지_않았으면_시작_점수_그대로다(self):
        result = self.apply()

        self.assertEqual(result.scores, self.scores)
        self.assertIsNone(result.new)

    def test_배운_만큼을_근거에_적는다(self):
        result = self.apply([rate(1, DIRECTION=1, WORK=1, CULTURE=5)])

        before, after = self.scores[0], result.scores[0]
        self.assertLess(after.scores["DIRECTION"], before.scores["DIRECTION"])
        self.assertLess(after.evidence["DIRECTION"]["learned"], 0)
        self.assertEqual(
            after.evidence["DIRECTION"]["startHigh"], before.scores["DIRECTION"] >= 0.5
        )
        # 시작 점수를 모르던 카테고리
        self.assertNotIn("CULTURE", before.scores)
        self.assertGreater(after.scores["CULTURE"], 0.5)
        self.assertEqual(after.evidence["CULTURE"], {"rated": True})
        self.assertGreater(after.uncertainty, 0)
        self.assertEqual(result.new.ratings, 1)
        self.assertTrue(result.new.is_used)

    def test_회사_단계만_있어도_배운다(self):
        result = self.apply(levels=[CompanyLevel(1, "EXCLUDED", NOW)])

        self.assertIsNotNone(result.new)
        self.assertEqual(result.new.ratings, 0)

    def test_평점을_모두_지우면_배운_것이_사라진다(self):
        result = self.apply(saved=self.saved("old"))

        self.assertEqual(
            [item.scores for item in result.scores],
            [item.scores for item in self.scores],
        )
        self.assertEqual(result.new.ratings, 0)

    def test_같은_자료면_다시_남기지_않는다(self):
        ratings = [rate(1)]

        self.assertIsNone(self.apply(ratings, saved=self.saved()).new)
        self.assertIsNotNone(self.apply(ratings, saved=self.saved("old")).new)
        yesterday = self.saved(at=NOW - timedelta(days=1))
        self.assertIsNotNone(self.apply(ratings, saved=yesterday).new)

    def test_매길_공고가_아직_없으면_기다린다(self):
        source = TasteSource(
            Signals([rate(1)], [], [], []), dict(DEFAULT_WEIGHTS), "m", None
        )

        result = apply_taste([], [], source, NOW)

        self.assertEqual((result.scores, result.new), ([], None))

    def test_매길_공고가_없으면_앞의_되돌림_판정을_이어_쓴다(self):
        saved = self.saved()._replace(is_used=False)
        source = TasteSource(
            Signals([rate(1)], [], [], []), dict(DEFAULT_WEIGHTS), "m", saved
        )

        self.assertTrue(apply_taste([], [], source, NOW).is_reverted)

    def test_조금_움직여_가운데를_넘어도_처음_쪽을_적는다(self):
        result = self.apply([rate(number, 1 + number % 5) for number in range(1, 13)])

        crossed = 0
        for before, after in zip(self.scores, result.scores, strict=True):
            for name, start in before.scores.items():
                if (start >= 0.5) != (after.scores[name] >= 0.5):
                    crossed += 1
                    self.assertEqual(after.evidence[name]["startHigh"], start >= 0.5)
        self.assertGreater(crossed, 0)

    def test_계산할_수_있는_공고의_평점만_세고_늘면_다시_남긴다(self):
        ratings = [rate(1), rate(999)]

        self.assertEqual(self.apply(ratings).new.ratings, 1)
        self.assertIsNone(self.apply(ratings, saved=self.saved()).new)
        fewer = self.saved(ratings=0)
        self.assertIsNotNone(self.apply(ratings, saved=fewer).new)

    def test_시작_점수보다_나쁘면_되돌린다(self):
        self.check.return_value = check(is_better=False)

        result = self.apply([rate(1, stars=1, DIRECTION=1)])

        self.assertTrue(result.is_reverted)
        self.assertFalse(result.new.is_used)
        self.assertEqual(
            [(item.scores, item.evidence) for item in result.scores],
            [(item.scores, item.evidence) for item in self.scores],
        )
        self.assertEqual(set(result.new.parameters["weightShifts"].values()), {0.0})

    def test_비교는_하루에_한_번이고_그날은_판정을_이어_쓴다(self):
        self.check.return_value = check(is_better=False)
        validation = self.apply([rate(1)]).new.validation
        self.assertEqual(self.check.call_count, 1)
        self.check.return_value = check(is_better=True)

        same_day = self.apply([rate(2)], saved=self.saved("old", validation))
        self.assertTrue(same_day.is_reverted)
        self.assertEqual(self.check.call_count, 1)

        old = {**validation, "checkedOn": "2026-12-26"}
        self.assertFalse(
            self.apply([rate(2)], saved=self.saved("old", old)).is_reverted
        )

    def test_점수는_모두_0과_1_사이의_숫자다(self):
        result = self.apply([rate(number, 1 + number % 5) for number in range(1, 13)])

        values = [value for item in result.scores for value in item.scores.values()]
        self.assertTrue(np.isfinite(values).all())
        self.assertTrue(all(0 <= value <= 1 for value in values))


if __name__ == "__main__":
    unittest.main()
