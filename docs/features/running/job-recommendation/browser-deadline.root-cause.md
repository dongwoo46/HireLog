# Root-cause chain — 스크립트가 끝나지 않는 페이지를 읽으면 작업이 영원히 멈춤 (2회차 QA T4)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 페이지가 500ms 뒤 무한 루프를 돌면 브라우저 읽기가 반환도 예외도 없이 멈춤. 로그인 없는 등록으로 누구나 만들 수 있음 |
| Direct cause | `playwright_fetcher.py`와 `saramin_playwright_fetcher.py`의 `evaluate`·`content` 호출에는 제한시간이 없음 |
| Enabling structure | 제한시간을 호출마다 따로 주고, 한 주소를 읽는 전체 시간을 끊는 자리가 없음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/url/playwright_fetcher.py#_start_deadline` |
| Fixed layer | Enabling structure |
| Clause | LA19 |
| Changed files | `preprocess-pipeline/src/url/playwright_fetcher.py` · `preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py` |
| Measured | `python -m unittest tests.url_tests.test_public_proxy` · 150초 제한에 걸려 안 끝남 → 20건 31초 통과 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "launch_public_chromium\|chromium.launch" preprocess-pipeline/src` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py:49 | Fixed | 같은 타이머를 걺 |
| preprocess-pipeline/src/crawl/wanted_collector.py:126 | Left | 원티드 한 곳만 여는 수집기. 외부인이 주소를 정할 수 없음 |
