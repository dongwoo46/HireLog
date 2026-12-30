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
        # 남겨 두면 다른 시험이 company_profile 을 못 지움
        self.addCleanup(self.execute, "DROP TABLE IF EXISTS member_job_preference")
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS member_job_preference, member_company_interest, member,"
                " company_source_data, company_profile, crawl_candidate;"
                "CREATE TABLE member (id BIGSERIAL PRIMARY KEY, role VARCHAR(20) NOT NULL)"
            )
            for name in (
                "V14__create_crawl_candidate",
                "V15__add_crawl_candidate_detail",
                "V23__create_company_profile",
                "V32__create_member_job_preference",
                "V40__add_current_company_registration",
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

    def add_chosen_company(self, external_id):
        self.execute(
            "WITH added AS (INSERT INTO company_profile (platform, external_id, name)"
            f" VALUES ('WANTED', '{external_id}', '추가 회사') RETURNING id)"
            " INSERT INTO company_source_data"
            " (company_profile_id, source, status, payload, fetched_at)"
            " SELECT id, 'CHOSEN', 'FETCHED', '{}'::jsonb, now() FROM added"
        )

    def test_목록에서_추가한_회사는_공고가_없어도_모을_때까지_고른다(self):
        self.add_chosen_company(30)

        self.assertEqual(self.ids(), ["30"])
        repo.save_company(DSN, CompanyTarget("30", ""), PAYLOAD)
        self.assertEqual(self.ids(), [])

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

    def register(self, external_id):
        self.execute(
            "WITH added AS (INSERT INTO member (role) VALUES ('USER') RETURNING id)"
            " INSERT INTO member_job_preference (member_id, skills, wanted_domains,"
            " avoided_domains, current_company_external_id, created_at, updated_at)"
            f" SELECT id, '[]', '[]', '[]', '{external_id}', now(), now() FROM added"
        )

    def test_누가_등록한_지금_회사는_공고가_없어도_맨_앞에_고른다(self):
        self.add_posting(1, 10)
        self.register("30")
        self.register("30")

        self.assertEqual(self.ids(), ["30", "10"])
        self.assertEqual(self.ids(limit=1), ["30"])

    def test_국민연금에서_고른_사업장은_원티드에서_읽지_않는다(self):
        self.execute(
            "WITH added AS (INSERT INTO member (role) VALUES ('USER') RETURNING id)"
            " INSERT INTO member_job_preference (member_id, skills, wanted_domains,"
            " avoided_domains, current_company_external_id, current_company_workplace,"
            " created_at, updated_at)"
            " SELECT id, '[]', '[]', '[]', '111111-0123456789abcdef', '{}'::jsonb, now(), now()"
            " FROM added"
        )

        self.assertEqual(repo.fetch_company_targets(DSN, 10), [])

    def test_등록한_회사에_공고가_있으면_한_번만_고르고_공고의_이름을_쓴다(self):
        self.add_posting(1, 10, name="공고회사")
        self.add_posting(2, 20)
        self.register("10")

        targets = repo.fetch_company_targets(DSN, 10)

        self.assertEqual([t.external_id for t in targets], ["10", "20"])
        self.assertEqual(targets[0].name, "공고회사")

    def test_이미_모은_회사는_등록해도_다시_고르지_않는다(self):
        repo.save_company(DSN, CompanyTarget("30", "회사"), PAYLOAD)
        self.register("30")

        self.assertEqual(self.ids(), [])

    def test_이름을_모르는_실패는_알던_이름을_지우지_않는다(self):
        repo.record_company_failure(DSN, CompanyTarget("30", "회사"), "x", gone=False)
        repo.record_company_failure(DSN, CompanyTarget("30", ""), "x", gone=False)

        with psycopg.connect(DSN) as connection:
            names = connection.execute("SELECT name FROM company_profile").fetchall()
        self.assertEqual(names, [("회사",)])
