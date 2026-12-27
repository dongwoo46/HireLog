# 재리뷰 1회: 추천 화면과 «지금 계산»

- 검토 커밋: c1cecbe (7fd25de 이후 수정만)
- 리뷰어 실행: a19d5c29d34b4d2c3

## 1. 앞 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P1 | 고침 | 단계 필터로 0건이고 순위가 없으면 NOT_COMPUTED 를 보임(JobResults.tsx). 시험은 saveLevel.test.ts «추천 단계로 0건이면» |
| P2 | 고침 | 추천 계산이 도는 동안의 WAITING 은 지연으로 세지 않음. 시험은 waitsForRunningCompute |
| P5 | 고침 | 누른 기록을 목록 화면이 쥐고 있음 |
| P7 | 고침 | RecommendationBoardTest.changesLevelsWithWeights |
| P8 | 고침 | 7절과 ml-recommendation.md 의 강추 기준을 고침 |

P3, P4, P6, P9, P10, P11, P15 의 고침에서도 결함을 찾지 못함.

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| N1 | hirelog-web/src/components/jobs/JobResults.tsx:134 | label:failure-or-absence-reported-as-value | 상태를 아직 못 읽은 것과 계산한 적이 없는 것을 가리지 않아, 순위가 있는 회원에게도 «아직 계산하지 않았어요» 가 나올 수 있음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 상태 조회가 실패하면 틀린 안내가 남음 | 정합성 |
| N2 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendRequestJdbcStore.kt:24 | label:doc-claim-contradicts-code | 계산 도중 강제로 꺼지면 10분이 아니라 최대 1시간 뒤에 지연으로 알림 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 드묾. 기준을 더 줄이면 P2 가 되살아남 | 정합성 |

## 3. 처리

N1 은 고치고 시험을 더함. N2 는 설계 4절에 적음.

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22ec8ba4ed968920ec9eacec82acec9aa9222c2266696c6573223a5b5d2c2272756e73223a5b226131396435633239643334623464326333225d2c2274617267657473223a5b5d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d766965772d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2263316365636265323332356663313734626266373835376265333738666538333361643066343838227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2263316365636265323332356663313734626266373835376265333738666538333361643066343838227d7d7d -->
