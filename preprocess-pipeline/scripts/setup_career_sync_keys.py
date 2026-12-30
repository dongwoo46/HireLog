"""
사용자가 맥북에서 직접 한 번 실행. 커리어 동기화 키를 만들어 넣음

    python3 preprocess-pipeline/scripts/setup_career_sync_keys.py --member-id <회원 번호>

- GitHub secret 3개: 회원 번호, 동기화 키, 암호화 키 (배포 때 API 컨테이너에만 전달)
- ~/.config/hirelog/career-sync.env: 서버 주소와 동기화 키 (권한 600)
암호화 키는 맥북에 두지 않음. 값은 출력하지 않음
"""

import argparse
import base64
import os
import secrets
import subprocess
import sys
from pathlib import Path
from typing import Callable

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from recommend.career_sync import SyncError, require_https

CONFIG = Path.home() / ".config" / "hirelog" / "career-sync.env"
DEFAULT_URL = "https://hirelog.kro.kr"
REPO = Path(__file__).resolve().parents[2]
MEMBER_ID = "HIRELOG_CAREER_SYNC_MEMBER_ID"
SYNC_KEY = "HIRELOG_CAREER_SYNC_KEY"
ENCRYPTION_KEY = "HIRELOG_CAREER_SYNC_ENCRYPTION_KEY"
SECRET_NAMES = (MEMBER_ID, SYNC_KEY, ENCRYPTION_KEY)

PutSecret = Callable[[str, str], None]


def gh_secret(name: str, value: str) -> None:
    # 인자로 넘기면 프로세스 목록에 값이 보임
    try:
        subprocess.run(
            ["gh", "secret", "set", name],
            input=value,
            text=True,
            check=True,
            cwd=REPO,
        )
    except (OSError, subprocess.CalledProcessError) as error:
        raise SyncError(
            f"GitHub secret {name} 저장 실패: {type(error).__name__}"
        ) from None


def setup(config: Path, url: str, member_id: int, put_secret: PutSecret) -> None:
    if config.exists():
        # 다시 만들면 서버에 저장한 기록을 새 키로 전부 다시 올려야 함
        raise SyncError(f"이미 있음: {config} (새로 만들려면 이 파일을 지우고 실행)")
    url = require_https(url)
    values = {
        MEMBER_ID: str(member_id),
        SYNC_KEY: secrets.token_urlsafe(48),
        ENCRYPTION_KEY: base64.b64encode(secrets.token_bytes(32)).decode(),
    }
    for name, value in values.items():
        put_secret(name, value)
    # secret 저장 뒤에 씀. 중간에 실패하면 다시 실행해 셋 다 새로 만듦
    _write_private(
        config,
        f"HIRELOG_CAREER_SYNC_URL={url}\n{SYNC_KEY}={values[SYNC_KEY]}\n",
    )


def _write_private(path: Path, text: str) -> None:
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, "w", encoding="utf-8") as file:
        file.write(text)


def main() -> int:
    parser = argparse.ArgumentParser(description="커리어 동기화 키를 만들어 넣음")
    parser.add_argument("--member-id", type=int, required=True)
    parser.add_argument("--url", default=DEFAULT_URL)
    args = parser.parse_args()
    try:
        setup(CONFIG, args.url, args.member_id, gh_secret)
    except SyncError as error:
        raise SystemExit(str(error)) from None
    print(f"GitHub secret 저장: {', '.join(SECRET_NAMES)}")
    print(f"맥북 설정 저장: {CONFIG}")
    print("서버에는 다음 API 배포부터 적용됨")
    return 0


if __name__ == "__main__":
    sys.exit(main())
