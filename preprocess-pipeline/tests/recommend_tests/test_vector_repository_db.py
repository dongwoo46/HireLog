# tests/recommend_tests/test_vector_repository_db.py
#
# 줄별 벡터 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg

from recommend import vector_repository as repo
from recommend.vector_repository import LineVector

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
MODEL = "model-a"


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class VectorRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        migration = next(_MIGRATIONS.glob("V*__create_job_text_vector.sql"))
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS job_text_vector, job_summary CASCADE;"
                "CREATE TABLE job_summary (id BIGSERIAL PRIMARY KEY, brand_position_name TEXT NOT NULL,"
                " responsibilities TEXT NOT NULL, required_qualifications TEXT NOT NULL,"
                " is_active BOOLEAN NOT NULL DEFAULT TRUE)"
            )
            connection.execute(migration.read_text(encoding="utf-8"))

    def query(self, sql, *params):
        with psycopg.connect(DSN) as connection:
            return connection.execute(sql, params).fetchall()

    def add(self, active=True):
        return self.query(
            "INSERT INTO job_summary (brand_position_name, responsibilities, required_qualifications, is_active)"
            " VALUES ('백엔드', '업무 글', '자격 글', %s) RETURNING id",
            active,
        )[0][0]

    def ids(self, model=MODEL, limit=10):
        return [
            target.job_summary_id
            for target in repo.fetch_vector_targets(DSN, model, limit)
        ]

    def save(self, *lines):
        target = repo.fetch_vector_targets(DSN, MODEL, 1)[0]
        repo.save_vectors(DSN, MODEL, target, [LineVector(*line) for line in lines])
        return target

    def test_벡터가_없는_활성_공고를_새_것부터_고른다(self):
        first, second = self.add(), self.add()
        self.add(active=False)

        self.assertEqual(self.ids(), [second, first])
        self.assertEqual(self.ids(limit=1), [second])
        skipped = repo.fetch_vector_targets(DSN, MODEL, 10, {second})
        self.assertEqual([target.job_summary_id for target in skipped], [first])

    def test_저장한_공고는_글이_바뀔_때만_다시_고른다(self):
        posting = self.add()
        self.save(("RESPONSIBILITY", 0, [0.5, 0.25]), ("REQUIREMENT", 0, [1.0, 0.0]))
        self.assertEqual(self.ids(), [])
        self.assertEqual(self.ids(model="model-b"), [posting])

        self.query("UPDATE job_summary SET responsibilities = '바뀐 업무' RETURNING id")
        self.assertEqual(self.ids(), [posting])

    def test_다시_저장하면_줄어든_줄이_남지_않는다(self):
        self.add()
        self.save(("RESPONSIBILITY", 0, [0.5, 0.25]), ("RESPONSIBILITY", 1, [1.0, 0.0]))
        self.query("UPDATE job_summary SET responsibilities = '바뀐 업무' RETURNING id")
        target = self.save(("RESPONSIBILITY", 0, [0.0, 1.0]))

        rows = self.query(
            "SELECT section, line_no, embedding, text_hash FROM job_text_vector"
        )
        self.assertEqual(rows, [("RESPONSIBILITY", 0, [0.0, 1.0], target.text_hash)])


if __name__ == "__main__":
    unittest.main()
