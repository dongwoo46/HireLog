# tests/crawl_tests/test_missed_postings_e2e.py
#
# 새 공고가 장애 기록 없이 빠지는 경로를 실제 브라우저와 Postgres 로 확인
# 원티드 응답은 모두 가로채 외부 요청 없음. CRAWL_TEST_DSN 이 없으면 건너뜀
# 주의: 수집 표를 지우고 다시 만들므로 빈 시험용 DB 만 넘길 것

import json
import os
import unittest
from pathlib import Path
from typing import Optional
from unittest import mock
from urllib.parse import parse_qs, urlparse

import psycopg

from crawl import main, wanted_collector

DSN = os.environ.get("CRAWL_TEST_DSN", "")
_MIGRATIONS = (
    Path(__file__).resolve().parents[3] / "hirelog-api/src/main/resources/db/migration"
)
_TABLES = (
    "V14__create_crawl_candidate",
    "V15__add_crawl_candidate_detail",
    "V17__create_pipeline_run_and_system_incident",
    "V20__add_gone_count_to_crawl_candidate",
    "V23__create_company_profile",
    "V31__create_member_company_interest",
    "V32__create_member_job_preference",
    "V40__add_current_company_registration",
)
_PAGE_SIZE = 20
_LIST = "development:0-5"
_LIST_HTML = """
<html><body><div id="list">%s</div><script>
let offset = %d, busy = false;
addEventListener('scroll', async () => {
  if (busy || offset < 20) return;
  busy = true;
  try {
    const r = await fetch('/api/chaos/navigation/v1/results?limit=20&offset=' + offset);
    if (!r.ok) return;
    const body = await r.json();
    document.getElementById('list').insertAdjacentHTML('beforeend', body.data.join(''));
    offset = body.links.next && !body.stop ? offset + 20 : 0;
  } finally { busy = false; }
});
</script></body></html>
"""


def _card(job_id):
    return (
        f'<a href="/wd/{job_id}" style="display:block;height:200px">'
        '<span class="JobCard_JobCard__body__position__a1">백엔드</span>'
        '<span class="CompanyNameWithLocationPeriod_CompanyNameWithLocationPeriod__company__b2">회사</span>'
        "</a>"
    )


class _FakeWanted:
    """최신순 목록과 상세를 흉내 내는 사이트. 상세는 모두 404."""

    def __init__(self, job_ids):
        self.job_ids = list(job_ids)
        # 이 순번부터 추가 로딩이 고장
        self.broken_from: Optional[int] = None
        # error: 500, empty: 200 인데 빈 본문, silent: 다음 쪽이 있어도 화면이 요청하지 않음
        self.broken_as = "error"

    def publish(self, job_ids):
        self.job_ids = [*job_ids, *self.job_ids]

    def answer(self, route):
        url = urlparse(route.request.url)
        if url.path.startswith("/wdlist"):
            cards = [_card(i) for i in self.job_ids[:_PAGE_SIZE]]
            route.fulfill(
                status=200,
                content_type="text/html; charset=utf-8",
                body=_LIST_HTML % ("".join(cards), len(cards)),
            )
        elif url.path.startswith("/api/"):
            self._answer_next_page(route, int(parse_qs(url.query)["offset"][0]))
        else:
            route.fulfill(status=404, body="")

    def _answer_next_page(self, route, offset):
        broken = self.broken_from is not None and offset >= self.broken_from
        if broken and self.broken_as != "silent":
            route.fulfill(status=500 if self.broken_as == "error" else 200, body="")
            return
        end = offset + _PAGE_SIZE
        body = {
            "data": [_card(i) for i in self.job_ids[offset:end]],
            "links": {
                "next": f"/api/x?offset={end}" if end < len(self.job_ids) else None
            },
            "stop": broken,
        }
        route.fulfill(
            status=200, content_type="application/json", body=json.dumps(body)
        )


@unittest.skipUnless(DSN, "CRAWL_TEST_DSN 없음")
class MissedPostingsE2eTest(unittest.TestCase):
    def execute(self, sql):
        with psycopg.connect(DSN) as connection:
            connection.execute(sql)

    def setUp(self):
        # 남겨 두면 다른 시험이 company_profile 을 못 지움
        self.addCleanup(self.execute, "DROP TABLE IF EXISTS member_job_preference")
        with psycopg.connect(DSN) as connection:
            connection.execute(
                "DROP TABLE IF EXISTS member_job_preference, crawl_candidate, pipeline_run, system_incident,"
                " member_company_interest, member, company_source_data, company_profile;"
                "CREATE TABLE member (id BIGSERIAL PRIMARY KEY, role VARCHAR(20) NOT NULL)"
            )
            for name in _TABLES:
                connection.execute(
                    (_MIGRATIONS / f"{name}.sql").read_text(encoding="utf-8")
                )
        self.site = _FakeWanted(range(100, 0, -1))
        new_page = wanted_collector._new_page

        def offline_page(browser, blocked_urls):
            page = new_page(browser, blocked_urls)
            page.route("**/*", self.site.answer)
            wait = page.wait_for_timeout
            page.wait_for_timeout = lambda ms: wait(min(ms, 150))
            return page

        for patcher in (
            mock.patch.object(wanted_collector, "_new_page", offline_page),
            mock.patch.dict(main.LIST_URLS, {_LIST: main.LIST_URLS[_LIST]}, clear=True),
        ):
            patcher.start()
            self.addCleanup(patcher.stop)

    def crawl(self, max_scrolls=10, details=False):
        env = {
            "CRAWL_DB_DSN": DSN,
            "CRAWL_MAX_SCROLLS": str(max_scrolls),
            # 기본값(25)이면 계속 실패한 공고가 뒤로 밀려 네 번째 회차에 안 읽힘
            "CRAWL_MAX_DETAILS": "100",
        }
        run_details = main.run_details if details else mock.Mock()
        with (
            mock.patch.dict(os.environ, env),
            mock.patch.object(main, "run_details", run_details),
            mock.patch.object(main, "run_companies"),
            mock.patch.object(main, "run_rechecks"),
        ):
            return main.run()

    def publish_and_break(self):
        # 저장된 60건이 스크롤 한 묶음(40건)보다 길어야 다음 회차가 그 안에서 멈출 수 있음
        self.site.publish(range(200, 100, -1))
        self.site.broken_from = 60

    def query(self, sql):
        with psycopg.connect(DSN) as connection:
            return connection.execute(sql).fetchall()

    def new_ids(self):
        rows = self.query("SELECT url FROM crawl_candidate WHERE status <> 'BASELINE'")
        return {int(url.rsplit("/", 1)[1]) for (url,) in rows}

    def open_incidents(self):
        return {
            kind
            for (kind,) in self.query(
                "SELECT type FROM system_incident WHERE status = 'OPEN'"
            )
        }

    def test_추가_로딩이_실패하면_알리고_다음_회차에_빈_구간을_채운다(self):
        self.assertEqual(self.crawl(), main.EXIT_OK)
        self.publish_and_break()

        self.assertEqual(self.crawl(), main.EXIT_FAILED)
        self.assertEqual(self.open_incidents(), {"LIST_INCOMPLETE"})

        self.site.broken_from = None
        self.site.publish([201])
        self.assertEqual(self.crawl(), main.EXIT_OK)
        self.assertEqual(self.new_ids(), set(range(101, 202)))
        self.assertEqual(self.open_incidents(), set())

    def test_정상_응답인데_덜_읽혀도_알리고_다음_회차에_빈_구간을_채운다(self):
        for broken_as in ("empty", "silent"):
            with self.subTest(broken_as):
                self.setUp()
                self.crawl()
                self.publish_and_break()
                self.site.broken_as = broken_as

                self.assertEqual(self.crawl(), main.EXIT_FAILED)
                self.assertEqual(self.open_incidents(), {"LIST_INCOMPLETE"})

                self.site.broken_from = None
                self.assertEqual(self.crawl(), main.EXIT_OK)
                self.assertEqual(self.new_ids(), set(range(101, 201)))

    def test_스크롤_상한에_닿으면_알리고_다음_회차에_더_깊이_읽는다(self):
        self.crawl()
        self.site.publish(range(200, 100, -1))

        self.assertEqual(self.crawl(max_scrolls=1), main.EXIT_FAILED)
        self.assertEqual(self.open_incidents(), {"LIST_INCOMPLETE"})

        self.assertEqual(self.crawl(max_scrolls=1), main.EXIT_OK)
        self.assertEqual(self.new_ids(), set(range(101, 201)))

    def test_덜_읽은_회차가_이어져도_첫_빈_구간까지_읽는다(self):
        self.crawl()
        self.publish_and_break()
        self.crawl()
        self.site.publish(range(230, 200, -1))
        self.crawl()

        self.site.broken_from = None
        self.crawl()
        self.assertEqual(self.new_ids(), set(range(101, 231)))

    def test_기록을_남기지_못하고_끊긴_회차_뒤에도_빈_구간을_채운다(self):
        self.crawl()
        self.publish_and_break()
        with mock.patch.object(main, "finish_run", side_effect=RuntimeError("db down")):
            self.crawl()

        self.site.broken_from = None
        self.crawl()
        self.assertEqual(self.new_ids(), set(range(101, 201)))

    def test_덜_읽힌_기준선은_저장하지_않고_다음_회차에_다시_만든다(self):
        self.site.broken_from = 20
        self.assertEqual(self.crawl(), main.EXIT_FAILED)
        self.assertEqual(self.query("SELECT count(*) FROM crawl_candidate"), [(0,)])

        self.site.broken_from = None
        self.crawl()
        self.assertEqual(self.new_ids(), set())
        self.assertEqual(self.query("SELECT count(*) FROM crawl_candidate"), [(100,)])

    def test_정말_끝난_목록은_덜_읽은_것으로_보지_않는다(self):
        for job_ids in (range(17, 0, -1), range(20, 0, -1), range(50, 0, -1)):
            with self.subTest(cards=len(job_ids)):
                self.setUp()
                self.site.job_ids = list(job_ids)
                self.assertEqual(self.crawl(), main.EXIT_OK)
                self.assertEqual(self.crawl(), main.EXIT_OK)
                self.assertEqual(self.open_incidents(), set())

    def test_방금_목록에_있던_공고가_모두_404면_알리고_포기하지_않는다(self):
        self.crawl()
        self.site.publish(range(105, 100, -1))

        for _ in range(4):
            self.assertEqual(self.crawl(details=True), main.EXIT_FAILED)

        self.assertEqual(self.open_incidents(), {"DETAIL_GONE"})
        self.assertEqual(
            self.query(
                "SELECT DISTINCT status FROM crawl_candidate WHERE status <> 'BASELINE'"
            ),
            [("PENDING",)],
        )


if __name__ == "__main__":
    unittest.main()
