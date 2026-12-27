# tests/recommend_tests/test_taste_signal.py

import re
import unittest
from datetime import datetime
from pathlib import Path
from typing import Any, Dict

from recommend.categories import CATEGORIES
from recommend.taste_signal import (
    ASPECT_CATEGORIES,
    CompanyLevel,
    PostingAction,
    Rating,
    Signals,
    Trust,
    make_observations,
)

AT = datetime(2026, 12, 27)
_ASPECTS = (
    Path(__file__).resolve().parents[3]
    / "hirelog-api/src/main/kotlin/com/hirelog/api/relation/domain/type/RatingAspect.kt"
)


def rating(**values):
    fields: Dict[str, Any] = {
        "job_summary_id": 1,
        "stars": 4,
        "aspects": {},
        "reasons": {},
        "apply_intent": None,
        "source": "DIRECT",
        "rated_at": AT,
        **values,
    }
    return Rating(**fields)


def observe(ratings=(), applied=(), opened=(), levels=(), company_postings=None):
    signals = Signals(list(ratings), list(applied), list(opened), list(levels))
    return [
        (item.job_summary_id, item.categories, item.stars, item.trust)
        for item in make_observations(signals, company_postings or {})
    ]


class TasteSignalTest(unittest.TestCase):
    def test_총점과_지원_의향을_총점으로_배운다(self):
        cases = {"APPLY_NOW": 5, "CONSIDER": 3.5, "NO": 1.5}
        for intent, stars in cases.items():
            with self.subTest(intent=intent):
                self.assertEqual(
                    observe([rating(apply_intent=intent)]),
                    [(1, (), 4, Trust.HIGH), (1, (), stars, Trust.HIGH)],
                )

    def test_항목_별점을_카테고리로_옮긴다(self):
        found = observe([rating(aspects={"WORK": 5, "SCALE": 2, "COMPANY": 1})])

        self.assertEqual(
            found[1:],
            [
                (1, ("DIRECTION",), 5, Trust.HIGH),
                (1, ("SCALE",), 2, Trust.HIGH),
                (1, ("STABILITY", "COMPANY_GROWTH"), 1, Trust.HIGH),
            ],
        )

    def test_붙을_가능성_항목은_취향이_아니라_쓰지_않는다(self):
        aspects = {"DOCUMENT": 1, "ASSIGNMENT": 1, "INTERVIEW": 1}

        self.assertEqual(len(observe([rating(aspects=aspects)])), 1)

    def test_안정성과_성장세의_이유를_배운다(self):
        reasons = {"COMPANY": ["STABLE", "WELL_KNOWN"], "GROWTH": ["FAST_GROWING"]}
        aspects = {"COMPANY": 4, "GROWTH": 4}
        found = observe([rating(aspects=aspects, reasons=reasons)])

        self.assertIn((1, ("STABILITY",), 5, Trust.HIGH), found)
        self.assertIn((1, ("COMPANY_GROWTH",), 5, Trust.HIGH), found)

    def test_이유를_고른_항목만_더_믿을_수_있다(self):
        item = rating(aspects={"PAY": 2, "TECH": 3}, reasons={"PAY": ["LOWER_PAY"]})
        signals = Signals([item], [], [], [])

        self.assertEqual(
            [found.has_reason for found in make_observations(signals, {})],
            [False, True, False],
        )

    def test_지원과_원문_열기를_배운다(self):
        actions = [PostingAction(1, AT), PostingAction(2, AT)]

        self.assertEqual(
            observe([rating()], applied=actions, opened=actions),
            [
                (1, (), 4, Trust.HIGH),
                (1, (), 5, Trust.HIGH),
                (2, (), 5, Trust.HIGH),
                # 별점을 매기거나 지원한 공고는 원문을 연 것보다 분명한 값이 있음
            ],
        )
        self.assertEqual(observe(opened=actions[:1]), [(1, (), 3.5, Trust.LOW)])

    def test_회사_단계는_그_회사의_공고_하나로_배운다(self):
        levels = [
            CompanyLevel(7, "TOP", AT),
            CompanyLevel(8, "EXCLUDED", AT),
            CompanyLevel(9, "WATCHING", AT),
        ]
        found = observe(levels=levels, company_postings={7: 3, 8: 5})

        self.assertEqual(
            [(item[0], item[2], item[3]) for item in found],
            [(3, 5, Trust.MEDIUM), (5, 1, Trust.MEDIUM)],
        )
        self.assertNotIn("DIRECTION", found[0][1])

    def test_모든_항목이_카테고리에_이어진다(self):
        text = _ASPECTS.read_text(encoding="utf-8")
        aspects = set(re.findall(r"^    ([A-Z_]+),", text, re.M))
        self.assertLessEqual(
            aspects - {"DOCUMENT", "ASSIGNMENT", "INTERVIEW"}, set(ASPECT_CATEGORIES)
        )
        mapped = {name for names in ASPECT_CATEGORIES.values() for name in names}
        self.assertEqual(mapped, set(CATEGORIES))


if __name__ == "__main__":
    unittest.main()
