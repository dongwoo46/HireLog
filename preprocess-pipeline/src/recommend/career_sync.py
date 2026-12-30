# src/recommend/career_sync.py
#
# 맥북의 커리어 기록을 서버에 올림. 서버에서는 쓰지 않음
# 표준 라이브러리만 사용(일일 작업이 의존성 설치 없이 실행)
# 파일 이름과 본문은 출력하지 않음

import hashlib
import json
import re
from pathlib import Path
from typing import Callable, Dict, Iterator, List, NamedTuple, Optional, Tuple

MANIFEST_PATH = "/api/career-sync/manifest"
DOCUMENTS_PATH = "/api/career-sync/documents"
PROFILE_PATH = "/api/career-sync/profile"
# 커리어 파일의 재료. 이 종류가 바뀔 때만 다시 만듦
_PROFILE_KINDS = ("INTEREST_POSTING", "TOPIC_GAP")
# CareerSyncController.MAX_BATCH_BYTES 와 같은 값
MAX_BATCH_BYTES = 1024 * 1024

# 허용 목록. 이력서, 면접 준비, 대화 원본, 계정 목록은 대상 밖 (career-sync.md 7절)
_CAREER_SOURCES = (
    ("CAREER_LOG", "entries", "*.md"),
    ("INTEREST_POSTING", "jds", "*.md"),
    ("TOPIC_GAP", "priorities", "common-map.json"),
)
_PROBLEM_SOURCES = (("PROBLEM", "entries", "*.md"),)

# 모양만으로 비밀값인 것. 반복 길이를 묶어 큰 파일에서 제곱 시간이 되지 않게 함
_TOKEN = re.compile(
    r"-----BEGIN [A-Z ]{0,30}PRIVATE KEY(?: BLOCK)?-----"
    r"|\b(?:AKIA|ASIA)[0-9A-Z]{16}\b"
    r"|\bgh[pousr]_[A-Za-z0-9]{30}"
    r"|\bgithub_pat_[A-Za-z0-9_]{30}"
    r"|\bxox[abprs]-[A-Za-z0-9-]{10}"
    r"|\bsk-[A-Za-z0-9_-]{32}"
    r"|\bsk_(?:live|test)_[A-Za-z0-9]{16}"
    r"|\bglpat-[A-Za-z0-9_-]{20}"
    r"|\bGOCSPX-[A-Za-z0-9_-]{20}"
    r"|\bnpm_[A-Za-z0-9]{36}"
    r"|\bAIza[0-9A-Za-z_-]{35}"
    r"|\beyJ[\w-]{10,500}\.eyJ[\w-]{10,2000}\.[\w-]{10}"
    r"|hooks\.slack\.com/services/[A-Za-z0-9/]{20}"
    r"|\bBearer\s{1,3}(?=[A-Za-z._~+/=-]{0,200}\d)[A-Za-z0-9._~+/=-]{20}"
    r"|://[^\s/:@]{0,100}:[^\s/@${<*]{4,200}@"
)
# 이름과 값이 붙은 꼴. 잡는 범위는 career-sync.md 7절
_ASSIGNMENT = re.compile(
    # 값 이름이 아닌 tokens, tokenizer, CACHE_KEY, 암호화는 제외
    r"(?:(?i:password|passwd|passphrase|pwd|secret|credentials?|api[_-]?key"
    r"|token(?!s|iz|_bucket|_count|_limit|_type)|(?<=[_-])pass(?![a-z_-])"
    r"|(?:access|secret|private|encryption|sync|auth|signing|master|jwt)[_-]?key)"
    r"|비밀번호|비번|암호(?!화)|토큰)"
    r"[A-Za-z0-9_-]{0,40}"
    # 명령 인자 꼴(--password 값)은 구분 기호 없이 공백만
    r"(?:[ \t*`'\"]{0,8}(?:[:=|]|[은는])|(?<=--password)[ \t]|(?<=--token)[ \t])"
    # 값이 다음 줄이나 코드 블록 안에 있는 꼴
    r"[\s*`'\"<]{0,40}(?:```[A-Za-z]{0,20}\s{1,40})?"
    r"(?P<value>[A-Za-z0-9!@#$%^&+/=_.~-]{8,200})"
)
# request.token 처럼 코드를 가리키는 값
_REFERENCE = re.compile(r"[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)+")

Send = Callable[[str, str, bytes], Optional[dict]]


class SyncError(Exception):
    """메시지에 파일 이름과 본문을 싣지 않음."""


class LocalFile(NamedTuple):
    kind: str
    path: str
    content: str


class Collected(NamedTuple):
    files: List[LocalFile]
    secrets: int


class Report(NamedTuple):
    uploaded: int
    deleted: int
    oversized: int


def require_https(url: str) -> str:
    if not url.startswith("https://"):
        raise SyncError("https 주소만 사용")
    return url.rstrip("/")


def collect(career_dir: Path, problem_dir: Path) -> Collected:
    """허용한 파일을 읽음. 폴더나 파일이 통째로 없으면 실패(서버 기록 삭제 방지)."""
    files, secrets = [], 0
    for base, sources in (
        (career_dir, _CAREER_SOURCES),
        (problem_dir, _PROBLEM_SOURCES),
    ):
        for kind, folder, pattern in sources:
            paths = sorted((base / folder).glob(pattern))
            if not paths:
                raise SyncError(f"읽을 파일 없음: {kind}")
            for path in paths:
                content = _read(path, kind)
                if _has_secret(content):
                    secrets += 1
                else:
                    files.append(LocalFile(kind, f"{folder}/{path.name}", content))
    return Collected(files, secrets)


def _has_secret(content: str) -> bool:
    if _TOKEN.search(content):
        return True
    return any(
        _is_secret_value(found.group("value"), content[found.end() : found.end() + 2])
        for found in _ASSIGNMENT.finditer(content)
    )


def _is_secret_value(raw: str, following: str) -> bool:
    """글자와 숫자가 섞인 8자 이상. 함수 호출과 코드 참조는 제외."""
    value = raw.rstrip(".")
    called = following[:1] in ("(", "[") and following[1:].isascii()
    if called or _REFERENCE.fullmatch(value):
        return False
    mixed = re.search("[A-Za-z]", value) and re.search("[0-9]", value)
    return len(value) >= 8 and mixed is not None


def sync(files: List[LocalFile], send: Send) -> Report:
    """목록을 보내고 서버가 달라고 한 파일만 묶어 올림."""
    listed = _body(
        [{"kind": f.kind, "path": f.path, "sha256": _sha256(f.content)} for f in files]
    )
    wanted, deleted = _plan(files, listed, send)
    fitting = [f for f in wanted if len(_body([f._asdict()])) <= MAX_BATCH_BYTES]
    for body in _batches(fitting):
        send("PUT", DOCUMENTS_PATH, body)
    oversized = len(wanted) - len(fitting)
    # 서버는 올릴 것이 없다고 답한 때를 마지막 동기화 시각으로 기록
    if fitting and len(_plan(files, listed, send)[0]) != oversized:
        raise SyncError("올린 뒤에도 서버가 파일을 다시 요청")
    return Report(len(fitting), deleted, oversized)


def refresh_profile(
    files: List[LocalFile], state: Path, build: Callable[[], bytes], send: Send
) -> bool:
    """커리어 파일 재료가 지난번에 올린 뒤로 바뀌었으면 만들어 올림."""
    materials = [list(f) for f in files if f.kind in _PROFILE_KINDS]
    digest = _sha256(json.dumps(materials, ensure_ascii=False))
    if state.is_file() and state.read_text(encoding="utf-8") == digest:
        return False
    send("PUT", PROFILE_PATH, build())
    state.parent.mkdir(parents=True, exist_ok=True)
    state.write_text(digest, encoding="utf-8")
    return True


def _plan(
    files: List[LocalFile], listed: bytes, send: Send
) -> Tuple[List[LocalFile], int]:
    """(올려야 할 파일, 서버가 지운 건수)"""
    plan = send("POST", MANIFEST_PATH, listed)
    if plan is None:
        raise SyncError("목록 응답이 비어 있음")
    by_key: Dict[Tuple[str, str], LocalFile] = {(f.kind, f.path): f for f in files}
    wanted = [by_key[item["kind"], item["path"]] for item in plan["upload"]]
    return wanted, plan["deleted"]


def _batches(files: List[LocalFile]) -> Iterator[bytes]:
    empty = len(_body([]))
    batch: List[dict] = []
    size = empty
    for file in files:
        item = file._asdict()
        added = len(_body([item])) - empty
        if batch and size + added + 1 > MAX_BATCH_BYTES:
            yield _body(batch)
            batch, size = [], empty
        size += added + bool(batch)
        batch.append(item)
    if batch:
        yield _body(batch)


def _body(files: List[dict]) -> bytes:
    # 한글을 \uXXXX 로 늘리지 않음
    return json.dumps(
        {"files": files}, ensure_ascii=False, separators=(",", ":")
    ).encode()


def _read(path: Path, kind: str) -> str:
    try:
        # read_text 는 줄바꿈을 바꿔 서버 해시와 어긋남
        return path.read_bytes().decode("utf-8")
    except UnicodeDecodeError:
        raise SyncError(f"UTF-8 이 아닌 파일: {kind}") from None


def _sha256(content: str) -> str:
    return hashlib.sha256(content.encode()).hexdigest()
