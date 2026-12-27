# tests/recommend_tests/test_readiness.py

import unittest

from recommend_tests.score_samples import (
    OTHER_WORK,
    line,
    make_member,
    make_posting,
)

from recommend.readiness import read_readiness


def read(*marks, **judgement):
    rows = [
        line(mark, seed=number) for number, mark in enumerate(marks or [OTHER_WORK])
    ]
    posting = make_posting(1, rows, judgement=judgement)
    return read_readiness([posting], make_member())[0]


class ReadinessTest(unittest.TestCase):
    def test_부족한_주제를_요구하면_준비할_것을_알린다(self):
        self.assertEqual(read(), {"isReady": True})
        # 부족한 정도가 작은 주제는 막지 않음
        self.assertEqual(read("LEARNING"), {"isReady": True})
        self.assertEqual(
            read("OPERATION", "CONSISTENCY"),
            {"isReady": False, "topics": ["CONSISTENCY", "OPERATION"]},
        )

    def test_연차가_1년_모자란_것까지는_지원할_만하다(self):
        self.assertEqual(read(yearsGap=-1), {"isReady": True})
        # 허용한 1년은 다른 것이 모자라도 모자란 것에 넣지 않음
        self.assertEqual(
            read("CONSISTENCY", yearsGap=-1),
            {"isReady": False, "topics": ["CONSISTENCY"]},
        )
        self.assertEqual(read(yearsGap=-2), {"isReady": False, "shortYears": 2})
        for gap in (0, 3, None):
            self.assertEqual(read(yearsGap=gap), {"isReady": True})


if __name__ == "__main__":
    unittest.main()
