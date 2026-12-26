# tests/crawl_tests/test_nps_repository_db.py
#
# 국민연금 저장 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg

from crawl import nps_repository as repo
from crawl.company_repository import CompanyTarget, save_company

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
WANTED = {"info": {"name": "회사"}, "summary": None}
NPS = {"months": {"202611": {"employees": 70}}}


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class NpsRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS company_source_data, company_profile"
            )
            for name in (
                "V23__create_company_profile",
                "V29__add_no_match_to_company_source_data",
            ):
                sql = (_MIGRATIONS / f"{name}.sql").read_text(encoding="utf-8")
                connection.execute(sql)

    def add(self, external_id, name="회사"):
        save_company(DSN, CompanyTarget(external_id, name), WANTED)
        return self.query(
            "SELECT id FROM company_profile WHERE external_id = %s", external_id
        )[0][0]

    def query(self, sql, *params):
        with psycopg.connect(DSN) as connection:
            return connection.execute(sql, params).fetchall()

    def execute(self, sql):
        with psycopg.connect(DSN) as connection:
            connection.execute(sql)

    def ids(self, limit=10):
        return [target.profile_id for target in repo.fetch_nps_targets(DSN, limit)]

    def age(self, column, interval):
        self.execute(
            f"UPDATE company_source_data SET {column} = {column} - interval '{interval}'"
            " WHERE source = 'NPS'"
        )

    def test_원티드_정보가_있는_회사만_고른다(self):
        first, second = self.add("1"), self.add("2")
        self.execute(
            "INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '3', '못 읽음')"
        )

        self.assertEqual(self.ids(), [second, first])
        self.assertEqual(self.ids(limit=1), [second])
        target = repo.fetch_nps_targets(DSN, 1)[0]
        self.assertEqual(
            (target.name, target.wanted, target.stored), ("회사", WANTED, None)
        )

    def test_저장하면_출처마다_따로_남고_30일_뒤에_다시_고른다(self):
        profile_id = self.add("1")
        repo.save_nps(DSN, profile_id, NPS, {"salary": 1})

        self.assertEqual(
            self.query(
                "SELECT source, status, payload FROM company_source_data ORDER BY source"
            ),
            [
                ("ESTIMATE", "FETCHED", {"salary": 1}),
                ("NPS", "FETCHED", NPS),
                ("WANTED", "FETCHED", WANTED),
            ],
        )
        self.age("fetched_at", "29 days")
        self.assertEqual(self.ids(), [])
        self.age("fetched_at", "2 days")
        self.assertEqual(repo.fetch_nps_targets(DSN, 1)[0].stored, NPS)

    def test_추정할_수_없으면_추정값을_저장하지_않는다(self):
        repo.save_nps(DSN, self.add("1"), NPS, None)

        self.assertEqual(
            self.query("SELECT source FROM company_source_data ORDER BY source"),
            [("NPS",), ("WANTED",)],
        )

    def test_확인_못_한_회사는_이유를_남기고_30일_뒤에_다시_찾는다(self):
        profile_id = self.add("1")
        repo.save_nps_no_match(DSN, profile_id, "NO_EVIDENCE")

        self.assertEqual(
            self.query(
                "SELECT status, last_error, payload FROM company_source_data WHERE source = 'NPS'"
            ),
            [("NO_MATCH", "NO_EVIDENCE", None)],
        )
        self.assertEqual(self.ids(), [])
        self.age("fetched_at", "31 days")
        self.assertEqual(self.ids(), [profile_id])

        repo.save_nps(DSN, profile_id, NPS, None)
        self.assertEqual(
            self.query(
                "SELECT status, last_error FROM company_source_data WHERE source = 'NPS'"
            ),
            [("FETCHED", None)],
        )

    def test_다시_찾다가_실패해도_확인_못_한_이유를_남긴다(self):
        profile_id = self.add("1")
        repo.save_nps_no_match(DSN, profile_id, "NO_EVIDENCE")
        repo.record_nps_failure(DSN, profile_id, "GovApiError: HTTP 500")

        self.assertEqual(
            self.query(
                "SELECT status, last_error, attempt_count FROM company_source_data"
                " WHERE source = 'NPS'"
            ),
            [("NO_MATCH", "NO_EVIDENCE", 1)],
        )

    def test_확인_못_함이_모은_값을_지우지_않는다(self):
        profile_id = self.add("1")
        repo.save_nps(DSN, profile_id, NPS, None)
        repo.save_nps_no_match(DSN, profile_id, "NAME_NOT_FOUND")

        self.assertEqual(
            self.query(
                "SELECT status, payload FROM company_source_data WHERE source = 'NPS'"
            ),
            [("FETCHED", NPS)],
        )

    def test_실패한_회사는_뒤로_미루고_세_번째부터는_12시간_뒤에_다시_고른다(self):
        first, second = self.add("1"), self.add("2")

        self.assertEqual(repo.record_nps_failure(DSN, second, "HTTP 500"), 1)
        self.assertEqual(self.ids(), [first, second])
        repo.record_nps_failure(DSN, second, "HTTP 500")
        self.assertEqual(repo.record_nps_failure(DSN, second, "HTTP 500"), 3)
        self.assertEqual(self.ids(), [first])
        self.age("updated_at", "13 hours")
        self.assertEqual(self.ids(), [first, second])

    def test_다시_읽다가_실패해도_모은_값이_남고_다시_시도한다(self):
        profile_id = self.add("1")
        repo.save_nps(DSN, profile_id, NPS, None)
        self.age("fetched_at", "31 days")
        repo.record_nps_failure(DSN, profile_id, "HTTP 500")

        self.assertEqual(self.ids(), [profile_id])
        self.assertEqual(
            self.query(
                "SELECT status, payload, attempt_count FROM company_source_data WHERE source = 'NPS'"
            ),
            [("FETCHED", NPS, 1)],
        )


if __name__ == "__main__":
    unittest.main()
