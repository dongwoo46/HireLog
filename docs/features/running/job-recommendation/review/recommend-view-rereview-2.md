# 재리뷰 2회: 추천 화면과 «지금 계산»

- 검토 커밋: 6cc3771 (7fd25de 이후 수정)
- 리뷰어 실행: ae82ec5afa4fbcbde

## 1. 앞 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P1 | 고침 | JobResults.tsx 가 단계 필터로 0건이고 순위가 없으면 안내를 바꿈 |
| P2 | 고침 | RecommendRequestJdbcStore.kt 가 추천 계산이 도는 동안의 WAITING 을 지연에서 뺌 |
| P3 | 고침 | compute_request.py 가 failed 에 이 회원이 없으면 성공으로 봄 |
| P4 | 고침 | scheduler.py 가 다른 작업의 열린 실행도 닫음 |
| P5 | 고침 | 누른 기록을 목록 화면이 쥠 |
| P6 | 고침 | 요청을 먼저, 점수 시각을 나중에 읽음 |
| P7 | 고침 | RecommendationBoardTest.changesLevelsWithWeights |
| P8 | 고침 | 두 설계 문서의 옛 설명을 고침 |
| P9 | 고침 | 기다릴 것이 없어도 5분마다 확인 |
| P10 | 고침 | 누른 시각으로 셈. 부작용은 R1 |
| P11 | 고침 | completed 가 성공 조건에 들어감 |
| P15 | 고침 | «새 공고부터 보여요» 를 뺌 |
| N1 | 고침 | 상태를 못 읽은 것과 순위가 없는 것을 가림 |
| N2 | 고침 | 설계 4절에 최대 1시간과 까닭을 적음 |
| U2 | 고침 | 새 리뷰어가 대상 파일을 모두 열어 확인 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| R1 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendRequestJdbcStore.kt:30 | label:failure-or-absence-reported-as-value | 누른 지 3시간이 지난 뒤 수집기가 다시 켜지면 정상으로 계산하는데도 지연으로 봄 | 🟡 | 성능·손해 | 이번 수정 | 예 | 수집기가 3시간 넘게 꺼졌을 때만 나고 끝나면 풀림 | 정합성 |
| R2 | hirelog-web/src/components/jobs/JobResults.tsx:72 | label:doc-claim-contradicts-code | 커리어 파일이 없는데 추천 단계를 골라 0건이면 «계산하면 맞는 공고부터 보여요» 라고 함 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 파일 없이는 계산할 수 없음 | 정합성 |
| R3 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendRequestJdbcStore.kt:29 | label:failure-or-absence-reported-as-value | 앞 계산이 끝나고 요청을 집기까지 약 10초 동안은 지연으로 보일 수 있음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 앞 계산이 10분을 넘을 때만 나고 다음 확인에서 풀림 | 정합성 |

## 3. 처리

R1, R2 는 고치고 시험을 더함. R3 은 후속.
