# tests/recommend_tests/test_score_repository_db.py
#
# 점수 SQL 과 한 회차 전체를 실제 Postgres 에서 확인

import json
import unittest
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta

from recommend_tests.score_db import ACTIVE, DSN, ScoreDbCase
from recommend_tests.test_salary_model import make_companies, train

from recommend import score_repository as repo
from recommend.embedding_model import DIMENSION, MODEL_KEY
from recommend.score_repository import Prediction
from recommend.score_runner import run_scores
from recommend.start_score import PostingScore


class ScoreRepositoryDbTest(ScoreDbCase):
    def save(self, growth, evidence=None, number=1, uncertainty=None):
        score = PostingScore(number, {"GROWTH": growth}, evidence or {}, uncertainty)
        item = Prediction(score, {"isReady": True})
        return repo.save_predictions(DSN, ACTIVE, [item])

    def test_정지한_회원과_다른_판의_파일은_계산하지_않는다(self):
        self.assertEqual(repo.fetch_members(DSN, MODEL_KEY), [ACTIVE])
        self.assertEqual(repo.fetch_members(DSN, "old-model"), [])

    def test_저장한_커리어_파일을_그대로_읽는다(self):
        self.query(
            "INSERT INTO member_company_interest VALUES (1, 5, 'TOP'), (1, 6, 'EXCLUDED'), (2, 7, 'TOP') RETURNING 1"
        )

        member = repo.fetch_member(DSN, ACTIVE)

        self.assertEqual(member.interest_work.shape, (4, DIMENSION))
        self.assertEqual(member.interested_companies, {5})
        self.assertEqual(member.interest_skills, {"kotlin": 1.0, "kafka": 1 / 3})
        self.assertAlmostEqual(member.growth_need["CONSISTENCY"], 0.125)
        with self.assertRaises(LookupError):
            repo.fetch_member(DSN, 99)

    def test_벡터가_있는_활성_공고만_읽는다(self):
        self.add_posting(1)
        self.add_posting(2, has_vectors=False)
        self.add_posting(3, active=False)
        self.add_feature(1, {"companyId": 9})
        vectors = repo.fetch_vectors(DSN, MODEL_KEY)

        (posting,) = repo.fetch_postings(DSN, ACTIVE, vectors)

        self.assertEqual(posting.job_summary_id, 1)
        self.assertEqual(posting.work.shape, (1, DIMENSION))
        self.assertEqual(posting.company, {"companyId": 9})
        self.assertEqual(posting.tech_stack, ["kotlin", "redis"])
        self.assertTrue(posting.facts.is_remote)

    def test_크게_바뀐_공고만_새_행을_남기고_앞_행은_그대로_둔다(self):
        self.add_posting(1)
        self.assertEqual(self.save(0.50), 1)
        self.assertEqual(self.save(0.54), 0)
        self.assertEqual(self.save(0.56), 1)
        self.assertEqual(self.save(0.56, {"GROWTH": {"topics": ["OPERATION"]}}), 1)

        rows = self.query(
            "SELECT scores ->> 'GROWTH', computed_at FROM recommend_prediction ORDER BY id"
        )
        self.assertEqual([row[0] for row in rows], ["0.5", "0.56", "0.56"])
        self.assertEqual(sorted({row[1] for row in rows}), [row[1] for row in rows])

    def test_모르는_정도가_크게_바뀌어도_새_행을_남긴다(self):
        self.add_posting(1)
        self.save(0.5)
        self.assertEqual(self.save(0.5, uncertainty=0.8), 1)
        self.assertEqual(self.save(0.5, uncertainty=0.7), 0)
        self.assertEqual(self.save(0.5, uncertainty=0.5), 1)

    def test_30일이_지난_옛_점수만_지우고_그때의_마지막_점수는_남긴다(self):
        self.add_posting(1)
        self.add_posting(2)
        for growth in (0.1, 0.3, 0.5, 0.7):
            self.save(growth)
        self.save(0.9, number=2)
        ages = {0.1: 50, 0.3: 40, 0.5: 20, 0.7: 10, 0.9: 60}
        for growth, days in ages.items():
            self.query(
                "UPDATE recommend_prediction SET computed_at = computed_at - %s * interval '1 day'"
                " WHERE (scores ->> 'GROWTH')::float = %s RETURNING 1",
                days,
                growth,
            )

        self.save(0.7)

        kept = self.query("SELECT scores ->> 'GROWTH' FROM recommend_prediction")
        # 35일 전의 순위에 쓰인 0.3 과, 바뀐 적 없는 0.9 는 남음
        self.assertEqual({row[0] for row in kept}, {"0.3", "0.5", "0.7", "0.9"})

    def test_예상_연봉의_범위가_조금만_움직이면_새_행을_남기지_않는다(self):
        self.add_posting(1)
        self.save(0.5, {"PAY": {"low": 60_000_000, "high": 70_000_000}})

        near = {"PAY": {"low": 61_000_000, "high": 69_000_000}}
        self.assertEqual(self.save(0.5, near), 0)
        self.assertEqual(self.save(0.5, {"PAY": {**near["PAY"], "bonus": True}}), 1)
        far = {"PAY": {"low": 66_000_000, "high": 70_000_000, "bonus": True}}
        self.assertEqual(self.save(0.5, far), 1)

    def test_값이_깨진_벡터는_그_공고만_뺀다(self):
        self.add_posting(1)
        self.add_posting(2)
        self.query(
            "UPDATE job_text_vector SET embedding[1] = 'NaN' WHERE job_summary_id = 1 RETURNING 1"
        )

        with self.assertLogs("recommend.score_repository", level="WARNING"):
            self.assertEqual(set(repo.fetch_vectors(DSN, MODEL_KEY)), {2})

    def test_동시에_학습해도_모델_하나만_사용_중으로_남는다(self):
        trained = train(make_companies(80))
        repo.save_salary_model(DSN, trained)

        with ThreadPoolExecutor(4) as pool:
            jobs = [
                pool.submit(repo.save_salary_model, DSN, trained) for _ in range(12)
            ]
            for job in jobs:
                job.result()

        active = self.query(
            "SELECT count(*) FROM recommend_model WHERE status = 'ACTIVE'"
        )
        self.assertEqual(active, [(1,)])

    def test_말이_안_되는_회사_값은_모름으로_읽는다(self):
        self.add_posting(1)
        broken = {"averageSalary": -1, "employees": 0, "foundedYear": 0}
        self.add_feature(1, {"companyId": 9, "domain": "GAME", **broken})
        vectors = repo.fetch_vectors(DSN, MODEL_KEY)

        (posting,) = repo.fetch_postings(DSN, ACTIVE, vectors)

        self.assertEqual(posting.company, {"companyId": 9, "domain": "GAME"})
        self.assertEqual(repo.fetch_companies(DSN), [posting.company])

    def test_계산식이_바뀌면_모두_새로_남긴다(self):
        self.add_posting(1)
        self.save(0.5)
        self.query("UPDATE recommend_prediction SET scorer = 'old' RETURNING 1")

        self.assertEqual(self.save(0.5), 1)

    def test_비교_기준보다_나쁜_연봉_모델은_쓰지_않는다(self):
        trained = train(make_companies(80))
        self.assertIsNone(repo.fetch_salary_model(DSN))
        repo.save_salary_model(DSN, trained)
        self.assertEqual(repo.fetch_salary_model(DSN), trained.model)

        worse = trained.validation._replace(error=9.0)
        repo.save_salary_model(DSN, trained._replace(validation=worse))

        self.assertIsNone(repo.fetch_salary_model(DSN))
        statuses = self.query("SELECT status FROM recommend_model ORDER BY id")
        self.assertEqual(statuses, [("RETIRED",), ("CANDIDATE",)])
        now = datetime.now()
        self.assertTrue(repo.is_salary_trained_since(DSN, now - timedelta(days=1)))
        self.assertFalse(repo.is_salary_trained_since(DSN, now + timedelta(days=1)))

    def test_한_회차가_점수와_실행_기록을_남기고_다시_돌면_바뀐_것이_없다(self):
        for number in range(1, 7):
            self.add_posting(number)
            self.add_feature(number, {"companyId": number, "employees": number * 100})

        run_scores(DSN)
        run_scores(DSN)

        rows = self.query(
            "SELECT member_id, scores, computed_at FROM recommend_prediction"
        )
        self.assertEqual({row[0] for row in rows}, {ACTIVE})
        self.assertEqual((len(rows), len({row[2] for row in rows})), (6, 1))
        self.assertIn("FAME", rows[0][1])
        runs = self.query(
            "SELECT job_name, status, metrics FROM pipeline_run ORDER BY id"
        )
        self.assertEqual(
            [(run[0], run[1], run[2]["changed"]) for run in runs],
            [("recommend-score", "SUCCEEDED", 6), ("recommend-score", "SUCCEEDED", 0)],
        )
        self.assertNotIn("averageSalary", json.dumps(runs[0][2]))
        self.assertEqual(self.query("SELECT count(*) FROM system_incident"), [(0,)])

    def test_평점을_매기면_배운_취향과_점수를_같은_시각에_남긴다(self):
        for number in range(1, 7):
            self.add_posting(number)
        run_scores(DSN)
        self.rate(1, 5, aspect_ratings={"DIRECTION": 5})

        run_scores(DSN)
        run_scores(DSN)

        ((status, parameters, count, learned_at),) = self.query(
            "SELECT status, parameters, sample_count, created_at FROM recommend_model WHERE kind = 'TASTE'"
        )
        self.assertEqual((status, count), ("ACTIVE", 1))
        self.assertEqual(set(parameters["weightShifts"].values()), {0})
        (last,) = self.query("SELECT max(computed_at) FROM recommend_prediction")
        self.assertEqual(last, (learned_at,))
        rows = self.query(
            "SELECT uncertainty FROM recommend_prediction WHERE computed_at = %s",
            learned_at,
        )
        self.assertEqual(len(rows), 6)
        self.assertGreater(min(row[0] for row in rows), 0)


if __name__ == "__main__":
    unittest.main()
