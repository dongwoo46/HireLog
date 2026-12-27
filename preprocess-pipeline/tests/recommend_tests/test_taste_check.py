# tests/recommend_tests/test_taste_check.py

import unittest
from typing import Any
from unittest import mock

import numpy as np
from recommend_tests.taste_samples import NOW, WEIGHTS, make_space, observe, total

from recommend import taste_check
from recommend.taste_check import MIN_RATINGS, check_taste


class TasteCheckTest(unittest.TestCase):
    def setUp(self):
        self.space = make_space(count=80)
        self.order = np.random.default_rng(3).permutation(80) + 1

    def check(self, observations) -> Any:
        return check_taste(self.space, observations, WEIGHTS)

    def rate(self, stars_of, count=60):
        """먼저 매긴 공고부터 하루에 하나씩"""
        return [
            total(int(number), stars_of(int(number)), days_ago=count - day)
            for day, number in enumerate(self.order[:count])
        ]

    def likes_first_half(self, number):
        return 5 if number <= 40 else 1

    def test_취향이_뚜렷하면_시작_점수보다_낫다(self):
        check = self.check(self.rate(self.likes_first_half))

        self.assertTrue(check.is_better)
        self.assertLess(check.learned.error, check.start.error)
        self.assertGreater(check.learned.rank_correlation, 0.5)
        self.assertGreater(check.learned.good_share, check.start.good_share)

    def test_뒤의_평점은_앞_시점의_학습에_섞이지_않는다(self):
        observations = self.rate(self.likes_first_half)
        observations.append(observe(1, ("PAY",), 5, days_ago=0))
        with mock.patch.object(
            taste_check, "learn_taste", wraps=taste_check.learn_taste
        ) as learn:
            self.check(observations)

        self.assertGreater(learn.call_count, 1)
        for call in learn.call_args_list:
            _, known, _, now = call.args
            self.assertTrue(known)
            self.assertLess(max(item.at for item in known), now)
        self.assertLess(max(call.args[3] for call in learn.call_args_list), NOW)

    def test_뒤로_갈수록_반대로_매기면_낫지_않다(self):
        observations = [
            item._replace(stars=item.stars if day < 12 else 6 - item.stars)
            for day, item in enumerate(self.rate(self.likes_first_half, 32))
        ]

        self.assertFalse(self.check(observations).is_better)

    def test_평점_30건부터_비교한다(self):
        ratings = self.rate(self.likes_first_half, MIN_RATINGS)

        self.assertIsNone(self.check(ratings[1:]))
        self.assertIsNotNone(self.check(ratings))

    def test_고르게_뽑은_공고의_평점만_따로_잰다(self):
        ratings = self.rate(self.likes_first_half)
        self.assertIsNone(self.check(ratings).even)

        even = [item._replace(is_even=day % 2 == 0) for day, item in enumerate(ratings)]

        checked = self.check(even).even
        self.assertEqual(checked.ratings, 25)


if __name__ == "__main__":
    unittest.main()
