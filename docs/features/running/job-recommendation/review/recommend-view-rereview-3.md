# 재리뷰 3회: 추천 화면과 «지금 계산»

- 검토 커밋: c3ff475 (68d6bdc 이후 수정)
- 리뷰어 실행: a022c8aa38d8391d5

## 1. 앞 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| R1 | 고침 | 도는 계산이 있으면 RUNNING 도 지연으로 보지 않음 |
| R2 | 고침 | unrankedReason 이 파일 없음을 먼저 알림 |

R3 은 후속.

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| N3 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendRequestJdbcStore.kt:29 | label:failure-or-absence-reported-as-value | 수집기가 1시간 안쪽 간격으로 되풀이해 강제 종료되면 밀린 요청이 장애로 안 올라감 | 🟢 | 동작 무관 | 이번 수정 | 예 | 꺼진 계산이 남긴 기록을 도는 계산으로 봄 | 정합성 |

## 3. 처리

N3 은 사용자 결정(2026-12-28)으로 같은 PR 에서 고침. 수집기가 켜질 때 남은 기록을 닫고 장애로 올림.
