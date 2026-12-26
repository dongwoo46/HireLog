# tests/crawl_tests/test_admin_crawl_router.py

import unittest

from fastapi import FastAPI
from fastapi.testclient import TestClient

from crawl.admin_runner import AdminCrawlRunner
from embedding import admin_crawl_router


def _client(runner: AdminCrawlRunner) -> TestClient:
    app = FastAPI()
    app.include_router(admin_crawl_router.router)
    app.dependency_overrides[admin_crawl_router.get_runner] = lambda: runner
    return TestClient(app)


def _runner(run_fn, deferred=None, now=1000.0):
    clock = {"now": now}

    def spawn(task):
        if deferred is None:
            task()
        else:
            deferred.append(task)

    runner = AdminCrawlRunner(
        run_fn=run_fn,
        min_interval_seconds=600,
        monotonic=lambda: clock["now"],
        wall_clock=lambda: 1_700_000_000.0,
        spawn=spawn,
    )
    runner._clock = clock
    return runner


class AdminCrawlRouterTest(unittest.TestCase):

    def test_시작_요청은_STARTED_를_돌려준다(self):
        client = _client(_runner(lambda: 0))
        response = client.post("/admin/crawl/wanted")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["outcome"], "STARTED")

    def test_실행_중_요청은_ALREADY_RUNNING_을_돌려준다(self):
        deferred = []
        client = _client(_runner(lambda: 0, deferred=deferred))
        client.post("/admin/crawl/wanted")

        response = client.post("/admin/crawl/wanted")

        self.assertEqual(response.status_code, 200)
        body = response.json()
        self.assertEqual(body["outcome"], "ALREADY_RUNNING")
        self.assertEqual(body["state"], "RUNNING")

    def test_간격_안의_요청은_COOLDOWN_과_남은_초를_돌려준다(self):
        runner = _runner(lambda: 0)
        client = _client(runner)
        client.post("/admin/crawl/wanted")
        runner._clock["now"] += 100

        body = client.post("/admin/crawl/wanted").json()

        self.assertEqual(body["outcome"], "COOLDOWN")
        self.assertEqual(body["retry_after_seconds"], 500)

    def test_상태_조회는_현재_상태를_돌려준다(self):
        client = _client(_runner(lambda: 3))
        client.post("/admin/crawl/wanted")

        body = client.get("/admin/crawl/wanted/status").json()

        self.assertEqual(body["state"], "BLOCKED")
        self.assertEqual(body["exit_code"], 3)
        self.assertEqual(body["started_at_millis"], 1_700_000_000_000)
        self.assertEqual(body["finished_at_millis"], 1_700_000_000_000)

    def test_시작_전_상태_조회는_IDLE_이다(self):
        body = _client(_runner(lambda: 0)).get("/admin/crawl/wanted/status").json()
        self.assertEqual(body["state"], "IDLE")
        self.assertIsNone(body["exit_code"])


if __name__ == "__main__":
    unittest.main()
