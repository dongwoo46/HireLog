# Root-cause chain — 목록 하나를 못 열면 회차 전체가 멈춤 (2회차 QA T5)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 첫 목록이 접속 실패하면 읽은 목록 0개, 상세 0건. 대기 중인 공고도 처리하지 않음 |
| Direct cause | `main.py` `_collect_lists`가 `CollectNoCardsError`만 목록 단위로 잡아, 브라우저 오류는 `_collect`의 catch-all까지 올라감 |
| Enabling structure | 목록 단위 실패를 «카드 없음» 한 종류로만 정의해, 열지 못한 목록을 결과에 담을 자리가 없음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/crawl/main.py#_collect_lists` |
| Fixed layer | Enabling structure |
| Clause | label:required-state-not-designed |
| Changed files | `preprocess-pipeline/src/crawl/main.py` · `preprocess-pipeline/src/crawl/run_report.py` · `preprocess-pipeline/src/crawl/wanted_collector.py` |
| Measured | `python -m unittest tests.crawl_tests.test_main tests.crawl_tests.test_wanted_collector` · 43건 중 실패 1, 오류 1 → 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "collect_wanted_list_html\|collect_details" preprocess-pipeline/src/crawl` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/crawl/wanted_collector.py:103 | Fixed | 목록 실패로 넘기면 차단 뒤에도 다음 목록을 열어, 차단 응답이 있으면 `CollectBlockedError`로 올림 |
| preprocess-pipeline/src/crawl/wanted_collector.py:173 | Left | 상세는 이미 한 건 단위로 잡고 다음 공고로 넘어감 |
