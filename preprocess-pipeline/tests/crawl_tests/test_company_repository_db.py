# tests/crawl_tests/test_company_repository_db.py
#
# 회사 저장 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg
from psycopg.types.json import Jsonb

from crawl import company_repository as repo
from crawl.company_repository import CompanyTarget

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
PAYLOAD = {"info": {"name": "회사"}, "summary": None}


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class CompanyRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS member_company_interest, company_source_data,"
                " company_profile, crawl_candidate"
            )
            for name in (
                "V14__create_crawl_candidate",
                "V15__add_crawl_candidate_detail",
                "V23__create_company_profile",
            ):
                sql = (_MIGRATIONS / f"{name}.sql").read_text(encoding="utf-8")
                connection.execute(sql)

    def add_posting(self, job_id, company_id, name="회사"):
        detail = {"payload": {"company": {"company_id": company_id}}}
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, detail)"
                " VALUES (%s, 'WANTED', %s, '개발자', %s)",
                (f"https://www.wanted.co.kr/wd/{job_id}", name, Jsonb(detail)),
            )

    def ids(self, limit=10):
        return [target.external_id for target in repo.fetch_company_targets(DSN, limit)]

    def execute(self, sql):
        with psycopg.connect(DSN) as connection:
            connection.execute(sql)

    def test_최근_공고의_회사부터_한_번씩만_고른다(self):
        self.add_posting(1, 10)
        self.add_posting(2, 20)
        self.add_posting(3, 10)
        self.add_posting(4, None)

        self.assertEqual(self.ids(), ["10", "20"])
        self.assertEqual(self.ids(limit=1), ["10"])

    def test_이미_모은_회사는_새_공고가_올라와도_다시_고르지_않는다(self):
        self.add_posting(1, 10)
        repo.save_company(DSN, CompanyTarget("10", "회사"), PAYLOAD)
        self.add_posting(2, 10)

        self.assertEqual(self.ids(), [])

    def test_실패한_회사는_뒤로_미루고_세_번째부터는_12시간_뒤에_다시_고른다(self):
        self.add_posting(1, 10)
        self.add_posting(2, 20)
        target = CompanyTarget("20", "회사")

        self.assertEqual(
            repo.record_company_failure(DSN, target, "timeout", gone=False), 1
        )
        self.assertEqual(self.ids(), ["10", "20"])
        for _ in range(2):
            repo.record_company_failure(DSN, target, "timeout", gone=False)
        self.assertEqual(self.ids(), ["10"])

        self.execute(
            "UPDATE company_source_data SET updated_at = updated_at - interval '13 hours'"
        )
        self.assertEqual(self.ids(), ["10", "20"])

    def test_실패_뒤_성공하면_원본을_남기고_실패를_지운다(self):
        target = CompanyTarget("10", "회사")
        repo.record_company_failure(DSN, target, "timeout", gone=False)
        repo.save_company(DSN, target, PAYLOAD)

        with psycopg.connect(DSN) as connection:
            rows = connection.execute(
                "SELECT p.name, s.source, s.status, s.payload, s.attempt_count, s.last_error,"
                " s.fetched_at IS NOT NULL"
                " FROM company_source_data s JOIN company_profile p ON p.id = s.company_profile_id"
            ).fetchall()
        self.assertEqual(rows, [("회사", "WANTED", "FETCHED", PAYLOAD, 0, None, True)])

    def test_이미_모은_회사를_실패로_되돌리지_않는다(self):
        self.add_posting(1, 10)
        target = CompanyTarget("10", "회사")
        repo.save_company(DSN, target, PAYLOAD)
        repo.record_company_failure(DSN, target, "timeout", gone=False)

        self.assertEqual(self.ids(), [])

    def test_세_번_사라진_회사만_포기한다(self):
        self.add_posting(1, 10)
        self.add_posting(2, 20)
        for company_id, count in (("10", 3), ("20", 2)):
            for _ in range(count):
                repo.record_company_failure(
                    DSN, CompanyTarget(company_id, "회사"), "404", gone=True
                )

        repo.give_up_gone_companies(DSN, ["10", "20"])
        self.execute(
            "UPDATE company_source_data SET updated_at = updated_at - interval '13 hours'"
        )

        self.assertEqual(self.ids(), ["20"])
