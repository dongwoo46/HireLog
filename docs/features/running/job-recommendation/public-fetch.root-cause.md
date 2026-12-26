# Root-cause chain — 등록된 URL이 내부 주소, 끝없는 응답, 큰 응답을 읽음 (V1 남은 경로, V3)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 등록한 페이지의 이미지 주소로 내부 서버에 요청이 나감. 조금씩 끝없이 보내거나 아주 큰 응답을 주면 전처리 작업이 묶이거나 메모리를 다 씀. 10초 넘게 쉬는 응답은 잘린 채 성공으로 읽힘 |
| Direct cause | `admin_router.py` `_download_encode`가 중계기 없이 직접 요청함. `fetcher.py`가 본문을 상한 없이 한 번에 읽음. `public_proxy.py` `_forward`가 시간 초과를 정상 종료로 닫음 |
| Enabling structure | 외부 주소를 읽는 자리마다 `requests.get`을 따로 불러, 주소 검사와 상한을 넣을 공통 자리가 없음. 요청의 읽기 제한시간은 전체 시간을 막지 못함 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/url/fetcher.py#download_public` |
| Fixed layer | Enabling structure |
| Clause | LA19 |
| Changed files | `preprocess-pipeline/src/url/fetcher.py` · `preprocess-pipeline/src/url/public_proxy.py` · `preprocess-pipeline/src/embedding/admin_router.py` · `preprocess-pipeline/src/ocr/pipeline.py` |
| Measured | `python -m unittest tests.url_tests.test_public_proxy` · 12건 중 실패 5 → 실패 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "http_requests\|requests\.\(get\|post\)" preprocess-pipeline/src` 결과 3곳 모두 |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/embedding/admin_router.py:205 | Fixed | 이미지 내려받기가 중계기를 거치지 않아 내부 주소에 닿음 |
| preprocess-pipeline/src/ocr/pipeline.py:182 | Fixed | 중계기는 거쳤지만 크기 상한이 없음 |

확인하지 않은 것: 브라우저가 연 페이지의 스크립트가 끝나지 않는 경우의 전체 시간. 연결은 90초에 끊기지만 스크립트 실행 자체는 막지 않는다.
