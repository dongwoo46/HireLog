# src/embedding/admin_crawl_router.py

"""
Admin 원티드 수동 수집 라우터

역할:
- Spring Admin 경로에서 호출하는 HTTP 엔드포인트
- 수집은 백그라운드로 실행하고, 요청은 바로 돌려보낸다 (수집은 수 분 걸린다)
- 거절(실행 중, 최소 간격)도 200 으로 응답하고 outcome 으로 구분한다.
  기존 /admin/fetch-url 의 status 필드 방식과 같고, Spring WebClient 가 4xx 를 예외로 바꾸지 않아도 된다
"""

from typing import Optional

from fastapi import APIRouter, Depends
from pydantic import BaseModel

from crawl import main as crawl_main
from crawl.admin_runner import AdminCrawlRunner

router = APIRouter(prefix="/admin/crawl", tags=["admin-crawl"])

_runner = AdminCrawlRunner(run_fn=crawl_main.run)


def get_runner() -> AdminCrawlRunner:
    return _runner


class AdminCrawlStartResponse(BaseModel):
    """
    outcome:
      STARTED          수집을 시작했다
      ALREADY_RUNNING  이미 실행 중이라 시작하지 않았다
      COOLDOWN         마지막 실행이 끝난 지 얼마 안 돼 시작하지 않았다 (retry_after_seconds 뒤 가능)
    """
    outcome: str
    state: str
    retry_after_seconds: int


class AdminCrawlStatusResponse(BaseModel):
    """
    state: IDLE · RUNNING · SUCCEEDED · BLOCKED(원티드 차단) · CONFIG_ERROR · FAILED
    시각은 epoch 밀리초
    """
    state: str
    exit_code: Optional[int] = None
    started_at_millis: Optional[int] = None
    finished_at_millis: Optional[int] = None
    retry_after_seconds: int


@router.post("/wanted", response_model=AdminCrawlStartResponse)
def start_wanted_crawl(
    runner: AdminCrawlRunner = Depends(get_runner),
) -> AdminCrawlStartResponse:
    result = runner.start()
    return AdminCrawlStartResponse(
        outcome=result.outcome.value,
        state=runner.status().state,
        retry_after_seconds=result.retry_after_seconds,
    )


@router.get("/wanted/status", response_model=AdminCrawlStatusResponse)
def get_wanted_crawl_status(
    runner: AdminCrawlRunner = Depends(get_runner),
) -> AdminCrawlStatusResponse:
    status = runner.status()
    return AdminCrawlStatusResponse(
        state=status.state,
        exit_code=status.exit_code,
        started_at_millis=status.started_at_millis,
        finished_at_millis=status.finished_at_millis,
        retry_after_seconds=status.retry_after_seconds,
    )
