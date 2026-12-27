# tests/crawl_tests/test_recheck_repository_db.py
#
# 재확인 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: job_snapshot, job_summary, crawl_candidate 를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg
from psycopg.types.json import Jsonb

from crawl import recheck_repository as repo

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
# 조회에 쓰는 칸만 둔 최소 표. 나머지는 마이그레이션 파일 그대로
_BASE_TABLES = """
DROP TABLE IF EXISTS job_snapshot, job_summary, crawl_candidate,
    member_company_interest, member, company_source_data, company_profile;
CREATE TABLE member (id BIGSERIAL PRIMARY KEY, role VARCHAR(20) NOT NULL);
CREATE TABLE job_snapshot (
    id BIGSERIAL PRIMARY KEY, platform VARCHAR(30), source_url VARCHAR(1000),
    created_at TIMESTAMP NOT NULL);
CREATE TABLE job_summary (
    id BIGSERIAL PRIMARY KEY, job_snapshot_id BIGINT NOT NULL, is_active BOOLEAN NOT NULL DEFAULT TRUE,
    posting_status VARCHAR(20) NOT NULL DEFAULT 'OPEN', closed_date DATE);
"""
_DETAIL = {"payload": {"id": 1, "status": "active"}}


def _url(job_id):
    return f"https://www.wanted.co.kr/wd/{job_id}"


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class RecheckRepositoryDbTest(unittest.TestCase):
    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(_BASE_TABLES)
            for name in (
                "V14__create_crawl_candidate",
                "V15__add_crawl_candidate_detail",
                "V20__add_gone_count_to_crawl_candidate",
                "V23__create_company_profile",
                "V27__add_recheck_columns",
                "V31__create_member_company_interest",
            ):
                sql = (_MIGRATIONS / f"{name}.sql").read_text(encoding="utf-8")
                connection.execute(sql)

    def insert(self, job_id, days_ago=8, status="OPEN", active=True, closed_date=None):
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)"
                " VALUES (%s, 'WANTED', '회사', '개발자', 'SUBMITTED', %s)",
                (_url(job_id), Jsonb(_DETAIL)),
            )
            snapshot_id = connection.execute(
                "INSERT INTO job_snapshot (platform, source_url, created_at) VALUES ('WANTED', %s,"
                " timezone('Asia/Seoul', now()) - make_interval(days => %s)) RETURNING id",
                (_url(job_id), days_ago),
            ).fetchone()[0]
            connection.execute(
                "INSERT INTO job_summary (job_snapshot_id, is_active, posting_status, closed_date)"
                " VALUES (%s, %s, %s, %s)",
                (snapshot_id, active, status, closed_date),
            )
        return snapshot_id

    def row(self, snapshot_id, columns):
        with psycopg.connect(DSN) as connection:
            return connection.execute(
                f"SELECT {columns} FROM job_snapshot WHERE id = %s", (snapshot_id,)
            ).fetchone()

    def target_urls(self, limit=10):
        return [target.url for target in repo.fetch_recheck_targets(DSN, limit)]

    def test_열려_있고_7일_넘게_확인하지_않은_공고만_읽는다(self):
        self.insert(1)
        self.insert(2, days_ago=6)
        self.insert(3, status="CLOSED")
        self.insert(4, active=False)
        self.insert(5, closed_date="2020-01-01")

        self.assertEqual(self.target_urls(), [_url(1), _url(5)])

    def test_관리자가_제외한_회사의_공고는_읽지_않는다(self):
        self.insert(1)
        self.insert(2)
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "UPDATE crawl_candidate SET detail = jsonb_set(detail, '{payload,company}',"
                " '{\"company_id\": 5}') WHERE url = %s",
                (_url(1),),
            )
            connection.execute(
                "INSERT INTO member (role) VALUES ('ADMIN');"
                "INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '5', '회사');"
                "INSERT INTO member_company_interest (member_id, company_profile_id, level, created_at, updated_at)"
                " VALUES (1, 1, 'EXCLUDED', now(), now())"
            )

        self.assertEqual(self.target_urls(), [_url(2)])

    def test_확인한_공고는_다시_읽지_않는다(self):
        snapshot_id = self.insert(1)
        target = repo.fetch_recheck_targets(DSN, 10)[0]

        repo.save_checked(DSN, target, repo.Checked("hash", _DETAIL, False, False))

        self.assertEqual(self.target_urls(), [])
        self.assertEqual(
            self.row(
                snapshot_id,
                "raw_hash, raw_history, content_changed_at, apply_requested_at",
            ),
            ("hash", [], None, None),
        )

    def test_바뀐_공고는_이전_원본을_보관하고_반영을_요청한다(self):
        snapshot_id = self.insert(1)
        target = repo.fetch_recheck_targets(DSN, 10)[0]
        new = {"payload": {"id": 1, "status": "close"}}

        repo.save_checked(DSN, target, repo.Checked("new", new, True, True))

        history, changed_at, closed_at, requested_at = self.row(
            snapshot_id,
            "raw_history, content_changed_at, source_closed_at, apply_requested_at",
        )
        self.assertEqual(history[0]["detail"], _DETAIL)
        self.assertIsNotNone(changed_at)
        self.assertIsNotNone(closed_at)
        self.assertIsNotNone(requested_at)
        with psycopg.connect(DSN) as connection:
            saved = connection.execute("SELECT detail FROM crawl_candidate").fetchone()[
                0
            ]
        self.assertEqual(saved, new)

    def test_세_번_실패하면_12시간_동안_읽지_않는다(self):
        snapshot_id = self.insert(1)
        for _ in range(2):
            repo.record_check_failure(DSN, snapshot_id)
        self.assertEqual(self.target_urls(), [_url(1)])

        repo.record_check_failure(DSN, snapshot_id)

        self.assertEqual(self.target_urls(), [])

    def test_방금_실패한_공고는_맨_뒤로_간다(self):
        first = self.insert(1, days_ago=20)
        self.insert(2)
        repo.record_check_failure(DSN, first)

        self.assertEqual(self.target_urls(), [_url(2), _url(1)])

    def test_404를_세_번_확인하면_마감으로_반영을_요청한다(self):
        snapshot_id = self.insert(1)
        for _ in range(2):
            repo.record_gone(DSN, [snapshot_id])
        self.assertEqual(self.row(snapshot_id, "source_closed_at"), (None,))

        repo.record_gone(DSN, [snapshot_id])

        closed_at, requested_at = self.row(
            snapshot_id, "source_closed_at, apply_requested_at"
        )
        self.assertIsNotNone(closed_at)
        self.assertIsNotNone(requested_at)
        self.assertEqual(self.target_urls(), [])


if __name__ == "__main__":
    unittest.main()
