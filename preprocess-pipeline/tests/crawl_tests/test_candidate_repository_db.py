# tests/crawl_tests/test_candidate_repository_db.py
#
# 저장 SQL 을 실제 Postgres 에서 확인. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: crawl_candidate 를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import os
import unittest
from pathlib import Path

import psycopg

from crawl import candidate_repository as repo
from crawl.wanted_list_parser import CrawlCandidate

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)


def _candidate(job_id):
    return CrawlCandidate(
        f"https://www.wanted.co.kr/wd/{job_id}", "WANTED", "회사", "개발자"
    )


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class CandidateRepositoryDbTest(unittest.TestCase):

    def setUp(self):
        with psycopg.connect(DSN) as connection:
            connection.execute("DROP TABLE IF EXISTS crawl_candidate")
            for name in (
                "V14__create_crawl_candidate",
                "V15__add_crawl_candidate_detail",
                "V20__add_gone_count_to_crawl_candidate",
            ):
                sql = (_MIGRATIONS / f"{name}.sql").read_text(encoding="utf-8")
                connection.execute(sql)

    def row(self, job_id):
        with psycopg.connect(DSN) as connection:
            return connection.execute(
                "SELECT status, source_lists, detail, attempt_count, filter_reason"
                " FROM crawl_candidate WHERE url = %s",
                (_candidate(job_id).url,),
            ).fetchone()

    def test_새_공고를_먼저_읽고_남는_자리로_기존_공고를_읽는다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", True)
        repo.insert_candidates(DSN, [_candidate(1), _candidate(2)], "dev", False)

        self.assertEqual(self.row(1)[0], "BASELINE")
        repo.record_detail_failure(DSN, _candidate(2).url, "timeout")
        self.assertEqual(repo.fetch_detail_targets(DSN, 1), [_candidate(2).url])
        self.assertEqual(
            repo.fetch_detail_targets(DSN, 10), [_candidate(2).url, _candidate(1).url]
        )

    def test_세_번_못_읽은_새_공고는_기존_공고_뒤로_간다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", True)
        repo.insert_candidates(DSN, [_candidate(2)], "dev", False)
        for _ in range(3):
            repo.record_detail_failure(DSN, _candidate(2).url, "broken")

        self.assertEqual(
            repo.fetch_detail_targets(DSN, 10), [_candidate(1).url, _candidate(2).url]
        )

    def test_기존_공고도_상세를_저장하면_저장_대기가_되고_다시_읽지_않는다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", True)
        repo.save_detail(DSN, _candidate(1).url, {"payload": {"id": 1}})
        repo.insert_candidates(DSN, [_candidate(1)], "ax", True)

        self.assertEqual(self.row(1)[0], "PENDING")
        self.assertEqual(self.row(1)[2], {"payload": {"id": 1}})
        self.assertEqual(repo.fetch_detail_targets(DSN, 10), [])

    def test_기존_공고도_제외하거나_내려가면_대상에서_빠진다(self):
        repo.insert_candidates(DSN, [_candidate(1), _candidate(2)], "dev", True)
        repo.exclude_candidate(DSN, _candidate(1).url, "LOCATION")
        for _ in range(repo.MAX_GONE_ATTEMPTS):
            repo.record_detail_failure(DSN, _candidate(2).url, "404", gone=True)
        repo.give_up_gone(DSN, [_candidate(2).url])

        self.assertEqual((self.row(1)[0], self.row(2)[0]), ("EXCLUDED", "FAILED"))
        self.assertEqual(repo.fetch_detail_targets(DSN, 10), [])

    def test_공고가_모두_다른_목록과_겹쳐도_기준선_기록이_남는다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", True)
        for _ in range(2):
            repo.insert_candidates(DSN, [_candidate(1)], "ax", True)

        self.assertEqual(repo.fetch_initialized_lists(DSN), {"dev", "ax"})
        self.assertEqual(self.row(1)[1], ["dev", "ax"])

    def test_다른_목록의_기준선이_새_공고를_옛_공고로_바꾸지_않는다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", False)
        repo.insert_candidates(DSN, [_candidate(1)], "ax", True)

        self.assertEqual(self.row(1)[0], "PENDING")

    def test_이전_수집기가_남긴_대기_공고는_기준선이_된다(self):
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name)"
                " VALUES (%s, 'WANTED', '회사', '개발자')",
                (_candidate(1).url,),
            )
        repo.insert_candidates(DSN, [_candidate(1)], "dev", True)

        self.assertEqual(self.row(1)[:2], ("BASELINE", ["dev"]))

    def test_상세를_저장하면_실패_횟수를_비우고_대상에서_빠진다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", False)
        repo.record_detail_failure(DSN, _candidate(1).url, "timeout")
        repo.save_detail(DSN, _candidate(1).url, {"payload": {"id": 1}})

        status, _, detail, attempts, _ = self.row(1)
        self.assertEqual((status, detail, attempts), ("PENDING", {"payload": {"id": 1}}, 0))
        self.assertEqual(repo.fetch_detail_targets(DSN, 10), [])

    def test_내려간_공고는_세_번_확인하고_포기한다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", False)
        for _ in range(repo.MAX_GONE_ATTEMPTS):
            self.assertEqual(self.row(1)[0], "PENDING")
            repo.record_detail_failure(DSN, _candidate(1).url, "x" * 900, gone=True)
            repo.give_up_gone(DSN, [_candidate(1).url])

        self.assertEqual(self.row(1)[0], "FAILED")

    def test_다른_실패는_내려간_횟수에_넣지_않는다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", False)
        for _ in range(repo.MAX_GONE_ATTEMPTS):
            repo.record_detail_failure(DSN, _candidate(1).url, "timeout")
        repo.record_detail_failure(DSN, _candidate(1).url, "404", gone=True)
        repo.give_up_gone(DSN, [_candidate(1).url])

        self.assertEqual(self.row(1)[0], "PENDING")

    def test_읽기_실패는_포기하지_않고_새_공고_뒤로_미룬다(self):
        repo.insert_candidates(DSN, [_candidate(1), _candidate(2)], "dev", False)
        for _ in range(repo.MAX_GONE_ATTEMPTS + 2):
            repo.record_detail_failure(DSN, _candidate(1).url, "broken")

        self.assertEqual(self.row(1)[0], "PENDING")
        self.assertEqual(
            repo.fetch_detail_targets(DSN, 10), [_candidate(2).url, _candidate(1).url]
        )

    def test_덜_읽은_뒤_저장한_공고는_아는_공고에서_빠지고_기준선은_남는다(self):
        repo.insert_candidates(DSN, [_candidate(1), _candidate(2)], "dev", False)
        repo.insert_candidates(DSN, [_candidate(3)], "ax", True)

        self.assertEqual(
            repo.fetch_known_urls_until(DSN, "WANTED", 1),
            {_candidate(1).url, _candidate(3).url},
        )

    def test_제외하면_이유만_남는다(self):
        repo.insert_candidates(DSN, [_candidate(1)], "dev", False)
        repo.exclude_candidate(DSN, _candidate(1).url, "LOCATION")

        status, _, detail, _, reason = self.row(1)
        self.assertEqual((status, detail, reason), ("EXCLUDED", None, "LOCATION"))

    def test_NUL_문자는_DataError_로_거부된다(self):
        # detail_runner 가 이 예외만 공고 실패로 처리함
        repo.insert_candidates(DSN, [_candidate(1)], "dev", False)
        with self.assertRaises(psycopg.DataError):
            repo.save_detail(DSN, _candidate(1).url, {"payload": "a\x00b"})


if __name__ == "__main__":
    unittest.main()
