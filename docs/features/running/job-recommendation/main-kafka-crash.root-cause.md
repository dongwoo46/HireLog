# Root-cause chain — 전처리 워커가 충돌해도 종료코드가 0이고, 원래 오류가 정리 코드의 오류에 가려짐

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 워커 프로세스가 충돌해도 종료코드가 0으로 남음. 워커를 만들다 실패하면 로그에 원래 오류 대신 `UnboundLocalError`가 나옴 |
| Direct cause | `except Exception`이 기록만 하고 다시 던지지 않음. `finally`가 아직 만들지 않은 `producer` 변수를 닫으려 함 |
| Enabling structure | 만들기, 실행, 정리가 90줄짜리 함수 하나에 섞여 있어 어느 단계에서 실패했는지 정리 코드가 알 수 없었음. 이 파일을 지키는 시험도 없었음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `preprocess-pipeline/src/main_kafka.py#_run_ocr_process` |
| Fixed layer | Enabling structure |
| Clause | TT8 |
| Changed files | `preprocess-pipeline/src/main_kafka.py` · `preprocess-pipeline/tests/recommend_tests/test_main_schedulers.py` |
| Measured | `raise`를 지우면 `WorkerCrashTest`가 실패하고, 있으면 통과 |
| Recurrence | `WorkerCrashTest` 3개가 충돌 전달, 원래 오류 보존, 먼저 만든 producer 정리를 확인 |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rnE "except Exception|except:" preprocess-pipeline/src --include=*.py -A3` · `grep -rn "exitcode" preprocess-pipeline/src --include=*.py` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| preprocess-pipeline/src/main_kafka.py:200 | Fixed | TEXT, URL 워커 프로세스도 같은 꼴이라 함께 고침 |
| preprocess-pipeline/src/recommend/scheduler.py:87 | Fixed | 계산 프로세스의 종료코드를 정보 로그로만 남기던 것을 장애로 올림 |
| preprocess-pipeline/src/main.py:69 | Left | 옛 Redis 진입점. Dockerfile 이 실행하지 않음 |
