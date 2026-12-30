"""
맥북에서만 실행. 커리어 기록, 관심 공고, 주제별 부족, 문제해결 기록을 서버에 올림

    python3 preprocess-pipeline/scripts/sync_career_documents.py

설정은 ~/.config/hirelog/career-sync.env 의 두 줄
    HIRELOG_CAREER_SYNC_URL=https://...
    HIRELOG_CAREER_SYNC_KEY=...

파일 이름, 본문, 키는 출력하지 않음
"""

import json
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Dict, Optional

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from recommend.career_sync import Send, SyncError, collect, require_https, sync

CONFIG = Path.home() / ".config" / "hirelog" / "career-sync.env"
CAREER_DIR = Path.home() / "career-log"
PROBLEM_DIR = Path.home() / "problem-log"
TIMEOUT_SECONDS = 60


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """따라가면 키 헤더가 다른 주소(http 포함)로 나감."""

    def redirect_request(self, *args, **kwargs):
        return None


def read_config(path: Path) -> Dict[str, str]:
    if not path.is_file():
        raise SyncError(f"설정 파일 없음: {path}")
    lines = path.read_text(encoding="utf-8").splitlines()
    pairs = (line.split("=", 1) for line in lines if "=" in line)
    config = {name.strip(): value.strip() for name, value in pairs}
    missing = [
        name
        for name in ("HIRELOG_CAREER_SYNC_URL", "HIRELOG_CAREER_SYNC_KEY")
        if not config.get(name)
    ]
    if missing:
        raise SyncError(f"설정 값 없음: {', '.join(missing)}")
    return config


def sender(url: str, key: str) -> Send:
    opener = urllib.request.build_opener(_NoRedirect)

    def send(method: str, path: str, body: bytes) -> Optional[dict]:
        request = urllib.request.Request(
            url + path,
            data=body,
            method=method,
            headers={"Content-Type": "application/json", "X-Career-Sync-Key": key},
        )
        try:
            with opener.open(request, timeout=TIMEOUT_SECONDS) as response:
                answer = response.read()
        except urllib.error.HTTPError as error:
            raise SyncError(f"{method} {path} 거절: HTTP {error.code}") from None
        except (urllib.error.URLError, TimeoutError) as error:
            reason = getattr(error, "reason", error)
            raise SyncError(f"{method} {path} 접속 실패: {reason}") from None
        return json.loads(answer) if answer else None

    return send


def main() -> int:
    config = read_config(CONFIG)
    send = sender(
        require_https(config["HIRELOG_CAREER_SYNC_URL"]),
        config["HIRELOG_CAREER_SYNC_KEY"],
    )
    collected = collect(CAREER_DIR, PROBLEM_DIR)
    report = sync(collected.files, send)
    print(
        f"커리어 동기화: 대상 {len(collected.files)}, 올림 {report.uploaded}, "
        f"삭제 {report.deleted}, 비밀값 모양이라 뺌 {collected.secrets}, "
        f"1MB 초과라 뺌 {report.oversized}"
    )
    return 1 if report.oversized else 0


if __name__ == "__main__":
    sys.exit(main())
