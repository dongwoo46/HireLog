# tests/recommend_tests/test_score_repository_db.py
#
# 점수 SQL 과 한 회차 전체를 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import json
import os
import unittest
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta
from pathlib import Path

import numpy as np
import psycopg
from psycopg.types.json import Jsonb
from recommend_tests.test_profile_file import make_profile
from recommend_tests.test_salary_model import make_companies, train

from recommend import score_repository as repo
from recommend.embedding_model import DIMENSION, MODEL_KEY
from recommend.score_repository import Prediction
from recommend.score_runner import run_scores

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
_USED_MIGRATIONS = (
    "create_job_text_vector",
    "create_member_career_profile",
    "create_recommend_feature",
    "add_interest_skills_to_member_career_profile",
    "create_recommend_model",
    "create_recommend_prediction",
)
_TABLES_SQL = """
DROP TABLE IF EXISTS recommend_prediction, recommend_model, recommend_feature, member_career_profile,
       member_company_interest, job_text_vector, job_summary, member, pipeline_run, system_incident,
       crawl_candidate CASCADE;
CREATE TABLE member (id BIGINT PRIMARY KEY, status TEXT NOT NULL);
CREATE TABLE member_company_interest (member_id BIGINT, company_profile_id BIGINT, level TEXT);
CREATE TABLE job_summary (
    id BIGINT PRIMARY KEY, brand_position_name TEXT NOT NULL, position_category_name TEXT NOT NULL,
    responsibilities TEXT NOT NULL, required_qualifications TEXT NOT NULL, preferred_qualifications TEXT,
    benefits TEXT, additional_info TEXT, summary_text TEXT NOT NULL DEFAULT '', tech_stack TEXT,
    min_years SMALLINT, is_remote BOOLEAN, is_active BOOLEAN NOT NULL DEFAULT TRUE);
CREATE TABLE crawl_candidate (id BIGINT);
CREATE TABLE pipeline_run (id BIGSERIAL PRIMARY KEY, job_name TEXT, status TEXT, started_at TIMESTAMP,
    finished_at TIMESTAMP, metrics JSONB);
CREATE TABLE system_incident (id BIGSERIAL PRIMARY KEY, source TEXT, type TEXT, message TEXT, detail JSONB,
    status TEXT DEFAULT 'OPEN', resolution TEXT, resolved_at TIMESTAMP, first_occurred_at TIMESTAMP,
    last_occurred_at TIMESTAMP, occurrence_count INT DEFAULT 1);
CREATE UNIQUE INDEX ON system_incident (source, type) WHERE status = 'OPEN';
"""
_ACTIVE, _SUSPENDED = 1, 2


def unit(seed):
    row = np.random.default_rng(seed).normal(size=DIMENSION)
    return (row / np.linalg.norm(row)).tolist()


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class ScoreRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(_TABLES_SQL)
            for name in _USED_MIGRATIONS:
                path = next(_MIGRATIONS.glob(f"V*__{name}.sql"))
                connection.execute(path.read_text(encoding="utf-8"))
            for member, status in ((_ACTIVE, "ACTIVE"), (_SUSPENDED, "SUSPENDED")):
                connection.execute(
                    "INSERT INTO member VALUES (%s, %s)", (member, status)
                )
                self._add_profile(connection, member)

    def _add_profile(self, connection, member):
        profile = make_profile()
        connection.execute(
            "INSERT INTO member_career_profile (member_id, model, created_on, interest_work_vectors,"
            " interest_requirement_vectors, career_vectors, topics, topic_classifier, interest_skills, uploaded_at)"
            " VALUES (%s, %s, now(), decode(%s, 'base64'), decode(%s, 'base64'), decode(%s, 'base64'),"
            " %s, %s, %s, now())",
            (
                member,
                MODEL_KEY,
                *profile["vectors"].values(),
                Jsonb(profile["topics"]),
                Jsonb(profile["classifier"]),
                Jsonb(profile["skills"]),
            ),
        )

    def query(self, sql, *params):
        with psycopg.connect(DSN) as connection:
            return connection.execute(sql, params).fetchall()

    def add_posting(self, number, has_vectors=True, active=True):
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "INSERT INTO job_summary (id, brand_position_name, position_category_name, responsibilities,"
                " required_qualifications, tech_stack, is_active)"
                " VALUES (%s, '백엔드', 'IT / Software', '재택근무 하는 업무', '자격', 'kotlin, redis', %s)",
                (number, active),
            )
            for section in ("RESPONSIBILITY", "REQUIREMENT") if has_vectors else ():
                connection.execute(
                    "INSERT INTO job_text_vector VALUES (%s, %s, %s, 0, %s::real[], %s, now())",
                    (number, MODEL_KEY, section, unit(number), "h" * 32),
                )

    def add_feature(self, number, company, member=_ACTIVE):
        features = {"company": company, "judgement": {"matchedSkills": ["kotlin"]}}
        self.query(
            "INSERT INTO recommend_feature VALUES (%s, %s, %s, now()) RETURNING 1",
            member,
            number,
            Jsonb(features),
        )

    def save(self, growth, evidence=None, number=1):
        item = Prediction(number, {"GROWTH": growth}, evidence or {}, {"isReady": True})
        return repo.save_predictions(DSN, _ACTIVE, [item])

    def test_정지한_회원과_다른_판의_파일은_계산하지_않는다(self):
        self.assertEqual(repo.fetch_members(DSN, MODEL_KEY), [_ACTIVE])
        self.assertEqual(repo.fetch_members(DSN, "old-model"), [])

    def test_저장한_커리어_파일을_그대로_읽는다(self):
        self.query(
            "INSERT INTO member_company_interest VALUES (1, 5, 'TOP'), (1, 6, 'EXCLUDED'), (2, 7, 'TOP') RETURNING 1"
        )

        member = repo.fetch_member(DSN, _ACTIVE)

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

        (posting,) = repo.fetch_postings(DSN, _ACTIVE, vectors)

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

        (posting,) = repo.fetch_postings(DSN, _ACTIVE, vectors)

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
        self.assertEqual({row[0] for row in rows}, {_ACTIVE})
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


if __name__ == "__main__":
    unittest.main()
