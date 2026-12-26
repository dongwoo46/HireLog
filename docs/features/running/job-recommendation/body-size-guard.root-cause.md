# Root-cause chain — 브라우저로 읽은 큰 본문이 크기 검사를 지나거나 삼켜짐 (R2 남은 경로, S11)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 페이지가 `outerHTML` getter 를 바꾸면 10MB 를 넘는 본문이 성공으로 읽힘. 사람인은 크기 초과가 나도 빈 껍데기 정적 결과로 성공 처리 |
| Direct cause | `_read_html` 이 페이지 JS 세계에서 잰 크기만 검사함. `SaraminPlaywrightFetcher` 의 넓은 `except` 두 곳이 `BodyTooLargeError` 를 함께 잡음 |
| Enabling structure | 크기 상한 검사가 읽은 결과가 아니라 읽기 전 추정값에 걸려 있고, 상한 초과 예외가 일반 읽기 실패와 같은 갈래로 처리됨 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/url/playwright_fetcher.py#_read_html` |
| Fixed layer | Enabling structure |
| Clause | LA19 |
| Changed files | `preprocess-pipeline/src/url/playwright_fetcher.py` · `preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py` |
| Measured | `python -m unittest tests.url_tests.test_body_size_guard` · 3건 중 실패 3 → 실패 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rnE "require_body_size\|BodyTooLargeError" preprocess-pipeline/src` 와 사람인 fetcher 의 `except Exception` 전부 확인 |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py:124 | Fixed | 바깥 `except` 가 크기 초과를 정적 결과로 바꿈 |
| preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py:254 | Fixed | frame 추출의 `except` 가 크기 초과를 삼킴 |
| preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py:266 | Left | 정적 읽기는 상한 안에서 읽힌 다른 주소의 본문만 씀 |
