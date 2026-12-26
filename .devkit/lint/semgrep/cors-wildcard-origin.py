# devkit:test-exempt semgrep 사례 파일 — 이 파일 자체가 semgrep --test 시험(실행은 소비 레포 CI · 짝 연결은 tests/security-lint-wiring.test.js)
from fastapi.middleware.cors import CORSMiddleware
from starlette.middleware.cors import CORSMiddleware as StarletteCORS

ORIGINS = settings.CORS_ORIGINS


def wildcard_with_cookies(app):
    # ruleid: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_credentials=True)


def wildcard_regex_with_cookies(app):
    # ruleid: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origin_regex=".*", allow_credentials=True, allow_methods=["*"])


def starlette_alias(app):
    # ruleid: cors-wildcard-origin
    app.add_middleware(StarletteCORS, allow_credentials=True, allow_origins=["*"])


# devkit:test-exempt 리뷰 phase7v C-04 사례 셋 — 이 파일 자체가 semgrep --test 사례 · 짝 시험 tests/security-lint-wiring.test.js
def mixed_list_with_cookies(app):
    # ruleid: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origins=["https://a.example", "*"], allow_credentials=True)


def tuple_with_cookies(app):
    # ruleid: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origins=("*",), allow_credentials=True)


# ruleid: cors-wildcard-origin
MIDDLEWARE = [Middleware(CORSMiddleware, allow_origins=["*"], allow_credentials=True)]


def explicit_list_with_cookies(app):
    # ok: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origins=["https://a.example"], allow_credentials=True)


def other_middleware(app):
    # ok: cors-wildcard-origin
    app.add_middleware(GZipMiddleware, allow_origins=["*"], allow_credentials=True)


def explicit_origins(app):
    # ok: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origins=ORIGINS, allow_credentials=True)


def wildcard_without_cookies(app):
    # ok: cors-wildcard-origin
    app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_credentials=False)
