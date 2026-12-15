# src/crawl/admin_runner.py
#
# 관리자 화면에서 누른 수동 수집을 백그라운드로 한 번에 하나만 실행한다.
#
# - 실행 중이면 새 요청을 거절한다 (ALREADY_RUNNING)
# - 마지막 실행이 끝난 뒤 최소 간격 안이면 거절한다 (COOLDOWN). 원티드 요청을 연달아 보내지 않기 위함
# - 잠금은 이 프로세스 안에서만 유효하다. 06:00·18:00 스케줄러는 별도 프로세스라 겹쳐 돌 수 있고,
#   후보 저장이 URL UNIQUE 로 중복을 막아 결과는 안전하다
# - 시각은 시간대가 없는 epoch 밀리초로 내보낸다. 표시는 화면이 한다
# - 실행이 던진 예외는 메시지를 로그에 남기지 않는다. DB 접속 오류 메시지에 DSN 비밀번호가 실릴 수 있다

import logging
import math
import threading
import time
from dataclasses import dataclass
from enum import Enum
from typing import Callable, Optional

from crawl.main import EXIT_BLOCKED, EXIT_CONFIG, EXIT_FAILED, EXIT_OK

logger = logging.getLogger("crawl.admin_runner")

DEFAULT_MIN_INTERVAL_SECONDS = 600

STATE_IDLE = "IDLE"
STATE_RUNNING = "RUNNING"
STATE_SUCCEEDED = "SUCCEEDED"
STATE_BLOCKED = "BLOCKED"
STATE_CONFIG_ERROR = "CONFIG_ERROR"
STATE_FAILED = "FAILED"

_STATE_BY_EXIT_CODE = {
    EXIT_OK: STATE_SUCCEEDED,
    EXIT_BLOCKED: STATE_BLOCKED,
    EXIT_CONFIG: STATE_CONFIG_ERROR,
    EXIT_FAILED: STATE_FAILED,
}


class StartOutcome(str, Enum):
    STARTED = "STARTED"
    ALREADY_RUNNING = "ALREADY_RUNNING"
    COOLDOWN = "COOLDOWN"


@dataclass(frozen=True)
class StartResult:
    outcome: StartOutcome
    retry_after_seconds: int = 0


@dataclass(frozen=True)
class RunStatus:
    state: str
    exit_code: Optional[int]
    started_at_millis: Optional[int]
    finished_at_millis: Optional[int]
    retry_after_seconds: int


def _spawn_daemon_thread(task: Callable[[], None]) -> None:
    threading.Thread(target=task, name="admin-crawl", daemon=True).start()


class AdminCrawlRunner:

    def __init__(
        self,
        run_fn: Callable[[], int],
        min_interval_seconds: int = DEFAULT_MIN_INTERVAL_SECONDS,
        monotonic: Callable[[], float] = time.monotonic,
        wall_clock: Callable[[], float] = time.time,
        spawn: Callable[[Callable[[], None]], None] = _spawn_daemon_thread,
    ):
        self._run_fn = run_fn
        self._min_interval_seconds = min_interval_seconds
        self._monotonic = monotonic
        self._wall_clock = wall_clock
        self._spawn = spawn

        self._lock = threading.Lock()
        self._state = STATE_IDLE
        self._exit_code: Optional[int] = None
        self._started_at_millis: Optional[int] = None
        self._finished_at_millis: Optional[int] = None
        self._finished_at_monotonic: Optional[float] = None

    def start(self) -> StartResult:
        with self._lock:
            if self._state == STATE_RUNNING:
                return StartResult(StartOutcome.ALREADY_RUNNING)

            remaining = self._cooldown_remaining()
            if remaining > 0:
                return StartResult(StartOutcome.COOLDOWN, remaining)

            self._state = STATE_RUNNING
            self._exit_code = None
            self._started_at_millis = self._now_millis()
            self._finished_at_millis = None

        try:
            self._spawn(self._execute)
        except Exception as exc:
            logger.error(
                "[CRAWL_ADMIN_SPAWN_ERROR]", extra={"error_type": type(exc).__name__}
            )
            self._finish(None)
            raise

        return StartResult(StartOutcome.STARTED)

    def status(self) -> RunStatus:
        with self._lock:
            return RunStatus(
                state=self._state,
                exit_code=self._exit_code,
                started_at_millis=self._started_at_millis,
                finished_at_millis=self._finished_at_millis,
                retry_after_seconds=self._cooldown_remaining(),
            )

    def _execute(self) -> None:
        try:
            exit_code = self._run_fn()
        except Exception as exc:
            logger.error(
                "[CRAWL_ADMIN_RUN_ERROR]", extra={"error_type": type(exc).__name__}
            )
            self._finish(None)
            return
        self._finish(exit_code)

    def _finish(self, exit_code: Optional[int]) -> None:
        with self._lock:
            self._state = (
                STATE_FAILED
                if exit_code is None
                else _STATE_BY_EXIT_CODE.get(exit_code, STATE_FAILED)
            )
            self._exit_code = exit_code
            self._finished_at_millis = self._now_millis()
            self._finished_at_monotonic = self._monotonic()

    def _cooldown_remaining(self) -> int:
        if self._state == STATE_RUNNING or self._finished_at_monotonic is None:
            return 0
        elapsed = self._monotonic() - self._finished_at_monotonic
        return max(0, math.ceil(self._min_interval_seconds - elapsed))

    def _now_millis(self) -> int:
        return round(self._wall_clock() * 1000)
