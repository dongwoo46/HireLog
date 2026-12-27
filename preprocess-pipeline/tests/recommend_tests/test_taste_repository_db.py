# tests/recommend_tests/test_taste_repository_db.py
#
# 취향을 배울 자료 읽기와 배운 취향 저장을 실제 Postgres 에서 확인

import unittest
from datetime import datetime
from typing import Any

import psycopg
from recommend_tests.score_db import ACTIVE, DSN, SUSPENDED, ScoreDbCase
from recommend_tests.test_salary_model import make_companies, train

from recommend import score_repository, taste_repository
from recommend.embedding_model import MODEL_KEY
from recommend.categories import DEFAULT_WEIGHTS
from recommend.score_repository import Prediction
from recommend.start_score import PostingScore
from recommend.taste_repository import NewTaste, TasteUpdate

_AT = datetime(2026, 12, 27, 9, 0)


class TasteRepositoryDbTest(ScoreDbCase):
    def source(self) -> Any:
        return taste_repository.fetch_taste_source(DSN, ACTIVE)

    def has_new(self):
        return taste_repository.has_new_signals(DSN, MODEL_KEY)

    def save(self, mark, is_used=True, at=_AT, member=ACTIVE):
        taste = NewTaste({"signals": mark}, {"isBetter": is_used}, 3, is_used)
        with psycopg.connect(DSN) as connection:
            taste_repository.save_taste(connection, member, taste, at)

    def test_평점과_행동과_비중을_읽는다(self):
        self.rate(1, 4, aspect_ratings={"PAY": 2}, fit_reasons={"PAY": ["LOWER_PAY"]})
        self.query(
            "INSERT INTO member_job_summary (member_id, job_summary_id, save_type)"
            " VALUES (1, 2, 'APPLY'), (1, 3, 'SAVED'), (2, 4, 'APPLY') RETURNING 1"
        )
        self.query(
            "INSERT INTO member_job_event VALUES (1, 5, 'SOURCE_OPENED', now()), (1, 5, 'SOURCE_OPENED', now()),"
            " (1, 6, 'OPENED', now()), (2, 7, 'SOURCE_OPENED', now()) RETURNING 1"
        )
        self.query(
            "INSERT INTO member_company_interest VALUES (1, 9, 'TOP') RETURNING 1"
        )

        source = self.source()

        (rating,) = source.signals.ratings
        self.assertEqual((rating.job_summary_id, rating.stars), (1, 4))
        self.assertEqual(rating.aspects, {"PAY": 2})
        self.assertEqual(rating.reasons, {"PAY": ["LOWER_PAY"]})
        self.assertEqual([item.job_summary_id for item in source.signals.applied], [2])
        self.assertEqual([item.job_summary_id for item in source.signals.opened], [5])
        self.assertEqual([item.level for item in source.signals.levels], ["TOP"])
        self.assertEqual(source.weights, DEFAULT_WEIGHTS)
        self.assertIsNone(source.saved)

        weights = "INSERT INTO member_recommend_weight VALUES (1, '{\"PAY\": 7}', now()) RETURNING 1"
        self.query(weights)
        self.assertEqual(self.source().weights, {"PAY": 7})

    def test_새_평점이_생기거나_지워지면_알아챈다(self):
        self.assertFalse(self.has_new())
        changes = (
            "INSERT INTO member_job_summary (member_id, job_summary_id, fit_rating, rated_at) VALUES (1, 1, 3, now())",
            "INSERT INTO member_job_summary (member_id, job_summary_id, fit_rating, rated_at) VALUES (1, 2, 3, now())",
            "UPDATE member_job_summary SET rated_at = rated_at + interval '1 second' WHERE job_summary_id = 2",
            "UPDATE member_job_summary SET fit_rating = NULL WHERE job_summary_id = 1",
            "INSERT INTO member_job_event VALUES (1, 5, 'SOURCE_OPENED', now())",
            "INSERT INTO member_company_interest VALUES (1, 9, 'TOP')",
            "DELETE FROM member_company_interest",
            "INSERT INTO member_recommend_weight VALUES (1, '{}', now())",
        )
        for change in changes:
            with self.subTest(change=change):
                self.query(change + " RETURNING 1")
                self.assertTrue(self.has_new())
                self.save(self.source().mark)
                self.assertFalse(self.has_new())

    def test_정지한_회원의_평점은_보지_않는다(self):
        self.query(
            "INSERT INTO member_company_interest VALUES (%s, 9, 'TOP') RETURNING 1",
            SUSPENDED,
        )

        self.assertFalse(self.has_new())

    def test_다른_판의_파일을_올린_회원은_보지_않는다(self):
        self.rate(1, 3)
        self.assertTrue(self.has_new())

        self.assertFalse(taste_repository.has_new_signals(DSN, "old-model"))

    def test_다른_회차가_먼저_남겼으면_옛_자료로_덮지_않는다(self):
        self.add_posting(1)
        self.save("a")
        prediction = Prediction(PostingScore(1, {"GROWTH": 0.5}, {}), {})
        new = NewTaste({"signals": "old"}, {}, 1, True)

        stale = TasteUpdate(new, None)
        saved = score_repository.save_predictions(DSN, ACTIVE, [prediction], stale)
        self.assertEqual((saved, self.source().saved.mark), (0, "a"))

        fresh = TasteUpdate(new, _AT)
        saved = score_repository.save_predictions(DSN, ACTIVE, [prediction], fresh)
        self.assertEqual((saved, self.source().saved.mark), (1, "old"))

    def test_배운_취향은_회원마다_하나만_사용_중이다(self):
        score_repository.save_salary_model(DSN, train(make_companies(80)))
        self.save("a")
        self.save("b", at=_AT.replace(hour=10))
        self.save("c", member=SUSPENDED)

        rows = self.query(
            "SELECT kind, member_id, status FROM recommend_model ORDER BY id"
        )
        self.assertEqual(
            rows,
            [
                ("SALARY", None, "ACTIVE"),
                ("TASTE", 1, "RETIRED"),
                ("TASTE", 1, "ACTIVE"),
                ("TASTE", 2, "ACTIVE"),
            ],
        )
        self.assertIsNotNone(score_repository.fetch_salary_model(DSN))
        self.assertEqual(self.source().saved.mark, "b")
        self.assertTrue(self.source().saved.is_used)

    def test_되돌린_취향은_사용_중이_되지_않는다(self):
        self.save("a")
        self.save("b", is_used=False, at=_AT.replace(hour=10))

        self.assertFalse(self.source().saved.is_used)
        active = "SELECT count(*) FROM recommend_model WHERE status = 'ACTIVE'"
        self.assertEqual(self.query(active), [(0,)])

    def test_파일을_지운_회원은_계산하지_않는다(self):
        self.query("DELETE FROM member_career_profile RETURNING 1")

        with self.assertRaises(LookupError):
            self.source()


if __name__ == "__main__":
    unittest.main()
