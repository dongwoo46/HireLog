# tests/recommend_tests/score_db.py
#
# 추천 SQL 을 실제 Postgres 에서 시험하는 준비. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import numpy as np
import psycopg
from psycopg.types.json import Jsonb
from recommend_tests.test_profile_file import make_profile

from recommend.embedding_model import DIMENSION, MODEL_KEY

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
    "create_member_recommend_weight",
    "add_taste_to_recommend_model",
    "add_uncertainty_to_recommend_prediction",
    "drop_career_vectors_from_member_career_profile",
    "create_recommend_request",
)
_TABLES_SQL = """
DROP TABLE IF EXISTS recommend_request, recommend_prediction, recommend_model, recommend_feature, member_career_profile,
       member_company_interest, member_recommend_weight, member_job_summary, member_job_event, job_text_vector, job_summary, member, pipeline_run, system_incident,
       crawl_candidate CASCADE;
CREATE TABLE member (id BIGINT PRIMARY KEY, status TEXT NOT NULL);
CREATE TABLE member_company_interest (
    member_id BIGINT, company_profile_id BIGINT, level TEXT, updated_at TIMESTAMP DEFAULT now());
CREATE TABLE member_job_summary (
    member_id BIGINT, job_summary_id BIGINT, save_type TEXT DEFAULT 'UNSAVED', updated_at TIMESTAMP DEFAULT now(),
    fit_rating SMALLINT, aspect_ratings JSONB, fit_reasons JSONB, apply_intent TEXT, rating_source TEXT, rated_at TIMESTAMP);
CREATE TABLE member_job_event (member_id BIGINT, job_summary_id BIGINT, kind TEXT, occurred_at TIMESTAMP);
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
ACTIVE, SUSPENDED = 1, 2


def unit(seed):
    row = np.random.default_rng(seed).normal(size=DIMENSION)
    return (row / np.linalg.norm(row)).tolist()


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class ScoreDbCase(unittest.TestCase):
    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(_TABLES_SQL)
            for name in _USED_MIGRATIONS:
                path = next(_MIGRATIONS.glob(f"V*__{name}.sql"))
                connection.execute(path.read_text(encoding="utf-8"))
            for member, status in ((ACTIVE, "ACTIVE"), (SUSPENDED, "SUSPENDED")):
                connection.execute(
                    "INSERT INTO member VALUES (%s, %s)", (member, status)
                )
                self._add_profile(connection, member)

    def _add_profile(self, connection, member):
        profile = make_profile()
        connection.execute(
            "INSERT INTO member_career_profile (member_id, model, created_on, interest_work_vectors,"
            " interest_requirement_vectors, topics, topic_classifier, interest_skills, uploaded_at)"
            " VALUES (%s, %s, now(), decode(%s, 'base64'), decode(%s, 'base64'),"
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

    def add_feature(self, number, company, member=ACTIVE):
        features = {"company": company, "judgement": {"matchedSkills": ["kotlin"]}}
        self.query(
            "INSERT INTO recommend_feature VALUES (%s, %s, %s, now()) RETURNING 1",
            member,
            number,
            Jsonb(features),
        )

    def rate(self, number, stars, days_ago=0.0, **values):
        rating = {
            "aspect_ratings": None,
            "fit_reasons": None,
            "apply_intent": None,
            "rating_source": "DIRECT",
            **values,
        }
        self.query(
            "INSERT INTO member_job_summary (member_id, job_summary_id, fit_rating, aspect_ratings, fit_reasons,"
            " apply_intent, rating_source, rated_at)"
            " VALUES (%s, %s, %s, %s, %s, %s, %s, timezone('Asia/Seoul', now()) - %s * interval '1 day') RETURNING 1",
            ACTIVE,
            number,
            stars,
            Jsonb(rating["aspect_ratings"] or {}),
            Jsonb(rating["fit_reasons"] or {}),
            rating["apply_intent"],
            rating["rating_source"],
            days_ago,
        )
