# tests/crawl_tests/test_gov_repository_db.py
#
# 정부 출처 저장 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg
from psycopg.types.json import Jsonb

from crawl import gov_repository as repo
from crawl.company_repository import (
    CompanyTarget,
    fetch_excluded_companies,
    save_company,
)

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
WANTED = {"info": {"name": "회사"}, "summary": None}
NPS = {"months": {"202611": {"employees": 70}}}


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class GovRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        # 남겨 두면 다른 시험이 company_profile 을 못 지움
        self.addCleanup(self.execute, "DROP TABLE IF EXISTS member_job_preference")
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS member_job_preference, member_company_interest, member,"
                " company_source_data, company_profile;"
                "CREATE TABLE member (id BIGSERIAL PRIMARY KEY, role VARCHAR(20) NOT NULL)"
            )
            for name in (
                "V23__create_company_profile",
                "V29__add_no_match_to_company_source_data",
                "V31__create_member_company_interest",
                "V32__create_member_job_preference",
                "V40__add_current_company_registration",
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
        return [target.profile_id for target in self.targets(limit=limit)]

    def targets(self, source="NPS", basis="WANTED", limit=10):
        return repo.fetch_gov_targets(DSN, source, basis, limit)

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
        target = self.targets(limit=1)[0]
        self.assertEqual((target.name, target.payloads), ("회사", {"WANTED": WANTED}))

    def test_원티드와_고른_사업장을_모두_가진_회사는_한_번만_고른다(self):
        first, second = self.add("1"), self.add("2")
        self.execute(
            "INSERT INTO company_source_data"
            " (company_profile_id, source, status, payload, fetched_at)"
            f" VALUES ({second}, 'CHOSEN', 'FETCHED', '{{}}'::jsonb, now())"
        )

        self.assertEqual(self.ids(), [second, first])

    def test_관리자가_제외한_회사만_건너뛴다(self):
        first, second, third = self.add("1"), self.add("2"), self.add("3")
        for profile_id, role, level in (
            (first, "ADMIN", "EXCLUDED"),
            (second, "USER", "EXCLUDED"),
            (third, "ADMIN", "WATCHING"),
        ):
            self.query(
                "WITH added AS (INSERT INTO member (role) VALUES (%s) RETURNING id)"
                " INSERT INTO member_company_interest"
                " (member_id, company_profile_id, level, created_at, updated_at)"
                " SELECT id, %s, %s, now(), now() FROM added RETURNING id",
                role,
                profile_id,
                level,
            )

        self.assertEqual(self.ids(), [third, second])
        self.assertEqual(fetch_excluded_companies(DSN), {"1"})

    def test_저장하면_출처마다_따로_남고_하루_뒤에_다시_고른다(self):
        profile_id = self.add("1")
        repo.save_gov_data(DSN, profile_id, {"NPS": NPS, "ESTIMATE": {"salary": 1}})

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
        self.age("fetched_at", "23 hours")
        self.assertEqual(self.ids(), [])
        self.age("fetched_at", "2 hours")
        self.assertEqual(self.targets()[0].payloads["NPS"], NPS)

    def test_안_읽은_회사가_먼저이고_다시_읽기는_오래된_것부터(self):
        older, newer, unread = self.add("1"), self.add("2"), self.add("3")
        repo.save_gov_data(DSN, older, {"NPS": NPS})
        self.age("fetched_at", "2 days")
        repo.save_gov_data(DSN, newer, {"NPS": NPS})
        self.age("fetched_at", "2 days")

        self.assertEqual(self.ids(), [unread, older, newer])
        self.assertFalse(self.targets()[1].was_unmatched)

    def test_넘겨받은_출처만_저장한다(self):
        repo.save_gov_data(DSN, self.add("1"), {"NPS": NPS})

        self.assertEqual(
            self.query("SELECT source FROM company_source_data ORDER BY source"),
            [("NPS",), ("WANTED",)],
        )

    def test_확인_못_한_회사는_이유를_남기고_하루_뒤에_다시_찾는다(self):
        profile_id = self.add("1")
        repo.save_no_match(DSN, profile_id, "NPS", "NO_EVIDENCE")

        self.assertEqual(
            self.query(
                "SELECT status, last_error, payload FROM company_source_data WHERE source = 'NPS'"
            ),
            [("NO_MATCH", "NO_EVIDENCE", None)],
        )
        self.assertEqual(self.ids(), [])
        self.age("fetched_at", "25 hours")
        self.assertEqual(self.ids(), [profile_id])
        self.assertTrue(self.targets()[0].was_unmatched)

        repo.save_gov_data(DSN, profile_id, {"NPS": NPS})
        self.assertEqual(
            self.query(
                "SELECT status, last_error FROM company_source_data WHERE source = 'NPS'"
            ),
            [("FETCHED", None)],
        )

    def test_다시_찾다가_실패해도_확인_못_한_이유를_남긴다(self):
        profile_id = self.add("1")
        repo.save_no_match(DSN, profile_id, "NPS", "NO_EVIDENCE")
        repo.record_gov_failure(DSN, profile_id, "NPS", "GovApiError: HTTP 500")

        self.assertEqual(
            self.query(
                "SELECT status, last_error, attempt_count FROM company_source_data"
                " WHERE source = 'NPS'"
            ),
            [("NO_MATCH", "NO_EVIDENCE", 1)],
        )

    def test_확인_못_함이_모은_값을_지우지_않는다(self):
        profile_id = self.add("1")
        repo.save_gov_data(DSN, profile_id, {"NPS": NPS})
        repo.save_no_match(DSN, profile_id, "NPS", "NAME_NOT_FOUND")

        self.assertEqual(
            self.query(
                "SELECT status, payload FROM company_source_data WHERE source = 'NPS'"
            ),
            [("FETCHED", NPS)],
        )

    def test_다른_회사로_드러난_값은_그_출처만_지우고_하루_뒤에_다시_찾는다(self):
        profile_id, other = self.add("1"), self.add("2")
        for each in (profile_id, other):
            repo.save_gov_data(DSN, each, {"NPS": NPS, "FSC": {"a": 1}})
        self.age("fetched_at", "31 days")

        repo.withdraw_gov_data(DSN, profile_id, "NPS", "NO_EVIDENCE")

        self.assertEqual(
            self.query(
                "SELECT source, status, payload, last_error FROM company_source_data"
                " WHERE company_profile_id = %s ORDER BY source",
                profile_id,
            ),
            [
                ("FSC", "FETCHED", {"a": 1}, None),
                ("NPS", "NO_MATCH", None, "NO_EVIDENCE"),
                ("WANTED", "FETCHED", WANTED, None),
            ],
        )
        self.assertEqual(self.ids(), [other])

    def test_실패한_회사는_뒤로_미루고_세_번째부터는_12시간_뒤에_다시_고른다(self):
        first, second = self.add("1"), self.add("2")

        self.assertEqual(repo.record_gov_failure(DSN, second, "NPS", "HTTP 500"), 1)
        self.assertEqual(self.ids(), [first, second])
        repo.record_gov_failure(DSN, second, "NPS", "HTTP 500")
        self.assertEqual(repo.record_gov_failure(DSN, second, "NPS", "HTTP 500"), 3)
        self.assertEqual(self.ids(), [first])
        self.age("updated_at", "13 hours")
        self.assertEqual(self.ids(), [first, second])

    def test_다시_읽다가_실패해도_모은_값이_남고_다시_시도한다(self):
        profile_id = self.add("1")
        repo.save_gov_data(DSN, profile_id, {"NPS": NPS})
        self.age("fetched_at", "31 days")
        repo.record_gov_failure(DSN, profile_id, "NPS", "HTTP 500")

        self.assertEqual(self.ids(), [profile_id])
        self.assertEqual(
            self.query(
                "SELECT status, payload, attempt_count FROM company_source_data WHERE source = 'NPS'"
            ),
            [("FETCHED", NPS, 1)],
        )

    def test_앞_출처를_모은_회사만_고르고_앞서_모은_값을_함께_준다(self):
        first, second = self.add("1"), self.add("2")
        repo.save_gov_data(DSN, first, {"NPS": NPS})
        repo.save_no_match(DSN, second, "NPS", "NO_EVIDENCE")

        found = self.targets("FSC", "NPS")

        self.assertEqual([target.profile_id for target in found], [first])
        self.assertEqual(found[0].payloads, {"WANTED": WANTED, "NPS": NPS})
        repo.save_no_match(DSN, first, "FSC", "NAME_NOT_FOUND")
        self.assertEqual(self.targets("FSC", "NPS"), [])

    def work_at(self, profile_id=None, external_id=None, former_name=None):
        """지금 막 등록한 지금 회사"""
        self.query(
            "WITH added AS (INSERT INTO member (role) VALUES ('USER') RETURNING id)"
            " INSERT INTO member_job_preference (member_id, skills, wanted_domains,"
            " avoided_domains, current_company_profile_id, current_company_external_id,"
            " current_company_former_name, current_company_registered_at, created_at, updated_at)"
            " SELECT id, '[]', '[]', '[]', %s, %s, %s, timezone('Asia/Seoul', now()), now(), now()"
            " FROM added RETURNING member_id",
            profile_id,
            external_id,
            former_name,
        )

    def test_누군가의_지금_회사는_맨_앞이고_제외했어도_고른다(self):
        first, second, third = self.add("1"), self.add("2"), self.add("3")
        self.query(
            "WITH added AS (INSERT INTO member (role) VALUES ('ADMIN') RETURNING id)"
            " INSERT INTO member_company_interest"
            " (member_id, company_profile_id, level, created_at, updated_at)"
            " SELECT id, %s, 'EXCLUDED', now(), now() FROM added RETURNING id",
            first,
        )
        self.assertEqual(self.ids(), [third, second])

        self.work_at(external_id="1")

        self.assertEqual(self.ids(), [first, third, second])

    def test_옛_이름은_지금_이름_뒤에_괄호로_붙인다(self):
        picked, plain = self.add("1", "새회사"), self.add("2", "다른회사")
        self.work_at(profile_id=picked, former_name="(주)옛회사")

        names = {target.profile_id: target.name for target in self.targets()}

        self.assertEqual(names, {picked: "새회사 (옛회사)", plain: "다른회사"})

    def test_등록보다_먼저_확인_못_한_출처는_바로_다시_찾는다(self):
        profile_id = self.add("1")
        repo.save_no_match(DSN, profile_id, "NPS", "NAME_NOT_FOUND")
        self.age("fetched_at", "1 hour")
        self.assertEqual(self.ids(), [])

        self.work_at(profile_id=profile_id)
        self.assertEqual(self.ids(), [profile_id])

        repo.save_no_match(DSN, profile_id, "NPS", "NAME_NOT_FOUND")
        self.assertEqual(self.ids(), [])

    def test_다시_찾기가_거듭_실패하면_12시간을_기다린다(self):
        profile_id = self.add("1")
        repo.save_no_match(DSN, profile_id, "NPS", "NAME_NOT_FOUND")
        self.age("fetched_at", "1 day")
        self.work_at(profile_id=profile_id)
        for _ in range(3):
            repo.record_gov_failure(DSN, profile_id, "NPS", "timeout")

        self.assertEqual(self.ids(), [])

    def choose(self, external_id="111111-0123456789abcdef", name="(주)가나"):
        """국민연금에서 사업장을 골라 막 등록한 회원"""
        workplace = {
            "name": name,
            "businessNo": "111111",
            "address": "서울특별시 관악구 관악로",
        }
        self.query(
            "WITH added AS (INSERT INTO member (role) VALUES ('USER') RETURNING id)"
            " INSERT INTO member_job_preference (member_id, skills, wanted_domains,"
            " avoided_domains, current_company_external_id, current_company_workplace,"
            " current_company_registered_at, created_at, updated_at)"
            " SELECT id, '[]', '[]', '[]', %s, %s, timezone('Asia/Seoul', now()), now(), now()"
            " FROM added RETURNING member_id",
            external_id,
            Jsonb(workplace),
        )
        return workplace

    def test_고른_사업장은_프로필과_대조_기준을_한_번만_만든다(self):
        workplace = self.choose()
        self.choose()

        repo.seed_chosen_companies(DSN)
        repo.seed_chosen_companies(DSN)

        self.assertEqual(
            self.query(
                "SELECT platform, external_id, name, source, status, payload"
                " FROM company_profile p JOIN company_source_data d ON d.company_profile_id = p.id"
            ),
            [
                (
                    "NPS",
                    "111111-0123456789abcdef",
                    "(주)가나",
                    "CHOSEN",
                    "FETCHED",
                    workplace,
                )
            ],
        )

    def test_고른_사업장은_원티드_없이_국민연금과_벤처를_읽고_맨_앞이다(self):
        collected = self.add("1")
        workplace = self.choose()
        repo.seed_chosen_companies(DSN)

        for source in ("NPS", "VENTURE"):
            found = self.targets(source)
            self.assertEqual([t.name for t in found], ["(주)가나", "회사"], source)
            self.assertEqual(found[0].payloads, {"CHOSEN": workplace})
            self.assertEqual(found[1].profile_id, collected)
        # 금융위는 국민연금을 확인한 뒤
        self.assertEqual(self.targets("FSC", "NPS"), [])
        repo.save_gov_data(DSN, self.targets()[0].profile_id, {"NPS": NPS})
        self.assertEqual([t.name for t in self.targets("FSC", "NPS")], ["(주)가나"])


if __name__ == "__main__":
    unittest.main()
