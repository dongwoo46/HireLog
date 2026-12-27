# 재리뷰 2회차: 추천 묶음 2 (1회차 지적을 고친 변경)

- 검토 대상: 7340acb 위의 미커밋 수정(이 기록과 함께 올린 커밋)
- 앞 회차: docs/features/running/job-recommendation/review/recommend-ml2-panel.md

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 1회차 지적을 고침 |
| 발견 | 8개 (🔴 0 · 🟡 4 · 🟢 4) |
| 머지 판정 | 가능. V40 이 main 에 먼저 들어가야 배포할 수 있음 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| R1 | preprocess-pipeline/src/recommend/posting_text.py:46 | label:missing-input-validation | «수상 경력 우대», «특수상황», «우수상품» 을 회사 수상으로 읽음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 낱말 안에서 맞음. 실제 885건에는 없음 | 코드 |
| R2 | hirelog-web/src/utils/recommendation.ts:69 | label:failure-or-absence-reported-as-value | 이용자 3,000명이 «0만 명» | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 쉼표로 적은 수를 새로 읽음 | 코드 |
| R3 | preprocess-pipeline/src/recommend/posting_text.py:37 | label:missing-input-validation | «Lead Generative AI», «눈치 볼 필요 없이» 를 버림 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 부정과 제외가 넓음 | 코드 |
| R4 | preprocess-pipeline/src/recommend/posting_text.py:12 | label:missing-input-validation | «1억 5천만 원», «3만 5천원» 을 이용자 수로 읽음 | 🟡 | 성능·손해 | 기존 | 아니오 | 이어 적은 뒤의 단위를 보지 않음 | 코드 |
| R5 | preprocess-pipeline/src/recommend/start_score.py:319 | label:failure-or-absence-reported-as-value | 7년 높은 요구 연차가 «5년 높음» | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 점수용으로 자른 값을 보임 | 코드 |
| R6 | preprocess-pipeline/src/recommend/score_runner.py:78 | FH6 | 연봉 학습만 실패해도 점수를 못 냈다고 알림 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 두 실패가 한 장애 | 코드 |
| R7 | hirelog-web/src/store/authStore.ts:54 | label:failure-or-absence-reported-as-value | 회원 조회가 한 번 실패하면 회원이 바뀐 것을 모름 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 앞 회원 번호를 잊음 | 코드 |
| R8 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/presentation/controller/RecommendationController.kt:26 | label:missing-input-validation | 비중 5.9 를 5로 저장 | 🟢 | 동작 무관 | 기존 | 아니오 | 소수를 말없이 자름 | 코드 |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P1~P6 | 고침 | 막음 6건을 코드에서 확인 |
| P7, P9, P11~P17, P20~P25 | 고침 | 운영 nginx 로그에 주소의 ? 뒤가 남는지는 확인 못 함 |
| P8 | 안 고침 | 일부만 고침. 근거는 보일 공고만 읽음. 오래된 행을 지우는 기준은 묶음 3에서 정함 |
| P10 | 안 고침 | 코드가 아니라 배포 순서로 지킴 |
| P18, P19 | 안 고침 | 일부만 고침. 남은 것은 R1, R3, R4, R8 |

## 3. 범위 밖 (안 본 것)

- 시험은 리뷰어가 돌리지 않음. 운영 DB 의 실행 계획과 nginx 설정은 보지 못함

## 4. 처리

R1~R8 을 같은 PR 에서 시험을 더해 고침. 고친 내용은 독립 리뷰를 다시 받지 않음

묶음 3으로 넘긴 것: 오래된 점수 행을 지우는 기준, 쓰지 않는 커리어 기록 벡터를 뺄지. 묶음 1을 배포한 뒤 정할 것: 값이 절반보다 적게 채워진 카테고리의 «정보 부족» 표시
