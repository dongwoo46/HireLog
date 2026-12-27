# 재리뷰 3회차: 추천 묶음 1 (90a537e..0daf93b)

- 리뷰어 실행: a63b6213f8c3a2d79

- 검토 커밋: 0daf93b. 뒤 커밋 b9726c9 는 문서만 바꿈
- 앞 회차: docs/features/running/job-recommendation/review/recommend-ml-panel.md, recommend-ml-rereview-1.md
- 통과 뒤 회차: 사람 결정 «마지막 고침만 리뷰하고 머지» (2026-12-27 팝업 답)

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 2회차 지적 5건을 고침 |
| 사람 요약 | 재리뷰 지적 5건을 고침 <br> 추천 재료 계산의 실행 상태와 로그, 커리어 파일 업로드, 벡터 계산의 장애 닫기 |
| 수정 지킴 확인 | 확인 불가(시험을 돌리지 말라는 지시) |
| 뮤테이션 | 못 잼(증분 실행 기록 없음) |
| 발견 | 5개 (🔴 0 · 🟡 2 · 🟢 3) |
| 머지 판정 | 가능 |
| 위험(LLM) | low. 상태값과 로그, 오류 응답만 바꿈 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence |
|---|---|---|---|---|---|---|---|---|---|---|
| R1 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureService.kt:117 | 보안 | SC23 | 보안 후속 1건. 고치기 전이라 내용은 공개 기록에 적지 않음 | 🟡 | 성능·손해 | 기존 | 아니오 | 막는 등급이 아니며 다음 묶음에서 고침 | 중간 |
| R2 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureService.kt:118 | 정확성 | AE13 | DB 오류면 at 이 늘 Spring 의 예외 변환 줄이고 SQLState, 제약 이름, 원인 예외가 남지 않음. RecommendFeatureScheduler.kt:56 도 같음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 회원 계산이 매시간 실패해도 로그만으로 원인을 못 찾음 | 높음 |
| R3 | preprocess-pipeline/src/recommend/vector_runner.py:67 | 정확성 | label:failure-or-absence-reported-as-value | 계산할 공고가 없는 회차가 VECTOR_CRASHED 만 닫고 VECTOR_FAILED, RUN_INTERRUPTED, MEMORY_LOW 는 열어 둠 | 🟢 | 동작 무관 | 기존 | 아니오 | 새 공고가 올 때까지 풀린 장애가 열려 보임 | 높음 |
| R4 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureScheduler.kt:45 | 정확성 | label:doc-claim-contradicts-code | 회원이 모두 실패한 회차도 장애 문구는 «일부 계산하지 못했어요» | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 실행은 실패인데 장애 기록은 일부 실패로 읽힘 | 높음 |
| R5 | hirelog-api/src/test/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureSchedulerTest.kt:52 | 회귀 시험 | TT8 | 스케줄러의 회차 실패 로그에서 예외 객체를 뺀 것을 확인하는 시험이 없음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 누가 예외 객체를 다시 넣어도 시험이 통과함 | 높음 |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| N1 | 고침 | RecommendFeature.kt:36, RecommendFeatureScheduler.kt:32-33, 시험 RecommendFeatureSchedulerTest.kt:77-90 |
| N2 | 고침 | RecommendFeatureService.kt:118-123, RecommendFeatureScheduler.kt:56. 지적한 두 로그는 막힘 |
| N3 | 고침 | vector_runner.py:66-69, run_repository.py:113-116, 시험 test_vector_runner.py:72, test_run_repository_db.py:105-110 |
| N4 | 고침 | vector_runner.py:122-127, safe_log.py:10, 시험 test_vector_runner.py:119 |
| N5 | 고침 | CareerProfileController.kt:47-52, GlobalExceptionHandler.kt:250-275 가 400 과 warn 으로 답함 |

## 3. 범위 밖 (안 본 것)

- 시험과 뮤테이션은 돌리지 않음
- 실제 DB 연결 끊김과 업로드 끊김은 재현하지 않음

## 4. 처리

R1~R5 는 막는 지적이 아니라 후속으로 넘김

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226136336236323133663863336132643739225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d6d6c2d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2239363330316539393934393734366635333066633765316437353065663862613465636235613139227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2262393732366339623333663530393166633835313836343762333138396135396466383763626437227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2262393732366339623333663530393166633835313836343762333138396135396466383763626437227d7d7d -->
