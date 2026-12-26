# Root-cause chain — 새 공고가 장애 기록 없이 영구히 빠짐 (QA Q1, Q2, Q3)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 추가 로딩 실패, 스크롤 상한, 상세 404가 나면 새 공고가 빠지는데 회차는 SUCCEEDED이고 장애가 0건. 다음 회차에도 채워지지 않음 |
| Direct cause | `wanted_collector.py` `_scroll_until_done`이 «카드가 안 늘었다»와 «상한»을 정상 종료로 돌려줌. `candidate_repository.py` `_DETAIL_FAILURE_SQL`이 404 3번이면 다른 공고 상태를 보지 않고 포기 |
| Enabling structure | 어디까지 읽었는지 기록하는 자리가 없음. 저장된 URL이면 «그 뒤는 다 본 공고»로 가정해, 덜 읽은 회차가 저장한 공고가 다음 회차의 멈춤 지점이 됨. 회차 결과에도 덜 읽음과 의심스러운 404를 담을 칸이 없음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/crawl/wanted_collector.py#_scroll_until_done` |
| Fixed layer | Enabling structure |
| Clause | label:failure-or-absence-reported-as-value |
| Changed files | `preprocess-pipeline/src/crawl/list_pages.py` · `preprocess-pipeline/src/crawl/wanted_collector.py` · `preprocess-pipeline/src/crawl/main.py` · `preprocess-pipeline/src/crawl/run_report.py` · `preprocess-pipeline/src/crawl/run_repository.py` · `preprocess-pipeline/src/crawl/candidate_repository.py` · `preprocess-pipeline/src/crawl/detail_runner.py` · `hirelog-web/src/components/admin/AdminIncidentTab.tsx` |
| Measured | `python -m unittest tests.crawl_tests.test_missed_postings_e2e` · 7건 중 실패 6 → 실패 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "is_caught_up\|fetch_known_urls\|_scroll_until_done\|record_detail_failure" preprocess-pipeline/src` 와 `_collect_list`를 끝내는 경로(예외, 빈 목록, 저장 실패, 기록 실패, 기준선) 대조 |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/crawl/main.py:153 | Fixed | 덜 읽힌 기준선을 저장하면 나머지 옛 공고가 새 공고로 저장됨. 저장하지 않고 다시 만듦 |
| preprocess-pipeline/src/crawl/run_repository.py:71 | Fixed | 결과를 못 남기고 끊긴 회차가 저장한 공고도 멈춤 지점이 됨. 시작할 때 번호를 먼저 남김 |

확인하지 않은 것: 추가 로딩이 200인데 내용이 비어 있는 경우는 진짜 끝과 구분하지 못한다. 실제 목록 3개(17건, 91건, 336건)는 2026-12-26에 모두 끝으로 바르게 판정됐다.
