# Root-cause chain — 본문이 큰 URL 등록이 Kafka 발행에서 실패 (T26)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 뽑아낸 본문이 약 1MB 를 넘는 URL 등록이 `MSG_SIZE_TOO_LARGE` 로 실패해 원인을 알 수 없음 |
| Direct cause | 줄 수 상한을 없앤 뒤 `canonical_map` 의 크기를 발행 전에 확인하는 자리가 없음 |
| Enabling structure | 본문 크기의 유일한 상한이 줄 수 상한에 암묵적으로 기대고 있었고, 메시지 한도는 코드에 없음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/preprocess/worker/kafka/kafka_jd_preprocess_url_worker.py#execute` |
| Fixed layer | Enabling structure |
| Clause | LA19 |
| Changed files | `preprocess-pipeline/src/preprocess/worker/kafka/kafka_jd_preprocess_url_worker.py` |
| Measured | `python -m unittest tests.preprocess_tests.test_url_worker_message_size` · 2건 중 실패 1 → 실패 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "canonical_map" preprocess-pipeline/src/preprocess/worker/kafka` 로 Kafka 발행 워커 3곳 확인 |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/preprocess/worker/kafka/kafka_jd_preprocess_text_worker.py:84 | Left | 입력이 50,000자에서 거절돼 메시지 한도에 닿지 않음 |
| preprocess-pipeline/src/preprocess/worker/kafka/kafka_jd_preprocess_ocr_worker.py:84 | Left | 입력이 이미지 글자 인식 결과이고 줄 수 상한 제거로 달라진 크기는 재지 않음 |
