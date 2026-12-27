# 합동 리뷰 1회차: 추천 화면과 «지금 계산»

- 검토 커밋: 7fd25de (origin/develop d2d90b9 대비)
- 리뷰어 실행: a4ca6eda6163e6875 · a19d5c29d34b4d2c3 · a3a261a9a75b7cdaf

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 숨어 있던 추천순을 첫 화면으로 두고, 최대 1시간 기다리던 계산을 바로 돌림 |
| 사람 요약 | 추천순을 첫 화면으로 두고 회원이 계산을 바로 시키게 함. API, 수집기 스케줄러, 웹 목록 화면을 건드림 |
| 위험(LLM) | medium. 새 테이블, 두 서버가 한 표로 주고받는 상태, 첫 화면 순서 변경이 함께 들어감 |
| 발견 | 15개 (🔴 1 · 🟡 6 · 🟢 8). 겹친 것을 합치기 전 21개(코드 6, 정합성 5, QA 10) |
| 머지 판정 | 불가. P1 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| P1 | hirelog-web/src/components/jobs/JobResults.tsx:37 | label:doc-claim-contradicts-code | 계산한 적이 없는데 추천순이 아닌 정렬에서 추천 단계를 고르면 «아직 계산하지 않았어요» 가 안 나옴 | 🔴 | 성능·손해 | 이 변경 | 아니오 | 조건 탓으로 알고 필터만 바꾸게 됨. 설계 3절의 요구 | 정합성 |
| P2 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendRequestJdbcStore.kt:21 | label:failure-or-absence-reported-as-value | 수집기가 앞 계산을 10분 넘게 하는 동안 기다리는 요청도 지연과 장애로 봄 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 재현함. 새 공고가 600건쯤 밀릴 때만 남 | 코드+정합성+QA |
| P3 | preprocess-pipeline/src/recommend/compute_request.py:18 | label:metric-measures-wrong-scope | 다른 회원의 점수 실패로 새 점수를 받은 회원의 요청도 실패로 끝남 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 재현함. 새 순위가 있는데 «계산하지 못했어요» 로 알림 | 코드+QA |
| P4 | preprocess-pipeline/src/recommend/scheduler.py:194 | label:resource-leak-on-abnormal-exit | 글을 읽던 중 강제로 끝나면 그 안에서 매기던 점수 실행이 RUNNING 으로 남음 (판정 갈림: 코드 🟡 · QA 🟢) | 🟡 | 성능·손해 | 이 변경 | 아니오 | 3시간 뒤 늦은 장애가 올라옴 | 코드+QA |
| P5 | hirelog-web/src/hooks/useRecommendCompute.ts:34 | label:required-state-not-designed | 누른 뒤 필터를 바꾸면 «새로 바뀐 점수가 없어요» 가 안 나옴 (판정 갈림: 코드·정합성 🟡 · QA 🟢) | 🟡 | 성능·손해 | 이 변경 | 아니오 | 누른 시각을 쥔 안내 줄이 사라졌다 다시 생김 | 코드+정합성+QA |
| P6 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/compute/RecommendComputeService.kt:31 | label:concurrent-write-conflict | 점수 시각을 먼저 읽어, 그 사이 끝난 요청이 «바뀐 점수 없음» 으로 보일 수 있음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 창이 매우 좁고 읽는 순서만 바꾸면 됨 | 코드 |
| P7 | hirelog-api/src/test/kotlin/com/hirelog/api/recommend/domain/RecommendationBoardTest.kt:122 | label:test-only-pure-layer-not-wiring | 비중을 바꾸면 강추 결과가 바로 바뀌는지 직접 보는 시험이 없음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 지금 동작은 맞음 | 정합성 |
| P8 | docs/features/running/job-recommendation/recommend-view.md:137 | label:doc-claim-contradicts-code | 7절과 상위 설계의 강추 기준에 옛 설명이 남음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 뒤에 읽는 사람이 옛 방식을 사실로 앎 | 정합성 |
| P9 | hirelog-web/src/utils/recommendCompute.ts:27 | label:doc-claim-contradicts-code | 화면을 그대로 두면 매시 계산이 끝나도 새 순위 안내가 안 나옴 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 설계 2절과 다름 | 코드+QA |
| P10 | preprocess-pipeline/src/recommend/compute_request.py:11 | label:failure-or-absence-reported-as-value | 되풀이해 꺼지면 시작 시각이 새로 찍혀 지연으로 안 잡힘 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 재현함 | QA |
| P11 | preprocess-pipeline/src/recommend/compute_request.py:18 | label:failure-or-absence-reported-as-value | 벡터 프로세스가 기록 전에 죽어도 요청이 성공으로 끝남 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 재현함. 장애는 따로 올라감 | QA |
| P12 | preprocess-pipeline/src/recommend/vector_runner.py:134 | label:metric-measures-wrong-scope | 중간 점수가 모델을 올린 채 남은 메모리를 재서 메모리 부족으로 볼 수 있음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 서버에 8GB 넘게 남아 있음 | QA |
| P13 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/compute/RecommendComputeService.kt:21 | label:redundant-work-per-item | 동시에 누르면 요청은 하나지만 재료 계산은 누른 만큼 돎 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 한 번에 1.5초이고 같은 값을 씀 | QA |
| P14 | hirelog-api/src/main/kotlin/com/hirelog/api/common/application/sse/SseEmitterManager.kt:20 | label:concurrent-write-conflict | API 가 둘일 때 다른 쪽이 알리면 화면의 종이 바로 안 바뀜 | 🟢 | 동작 무관 | 기존 | 아니오 | 배포가 겹치는 동안만. 알림은 저장됨 | QA |
| P15 | hirelog-web/src/utils/recommendCompute.ts:43 | label:doc-claim-contradicts-code | 추천순에서 강추를 골라 0건인데 «새 공고부터 보여요» 라고 함 | 🟢 | 동작 무관 | 이 변경 | 아니오 | P1 과 같은 자리의 문구 | 정합성 |

## 3. 처리

P1~P11, P15 는 같은 PR 에서 고침(c1cecbe). P12, P13, P14 는 후속.

QA 가 재현하지 못한 것(문제없음): 연결 6개의 동시 알림, 알리는 중 다시 누름, 계산 중 다시 누름, 계산 중 수집기 재시작.

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226134636136656461363136336536383735222c226131396435633239643334623464326333222c226133613236316139613735623763646166225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061346361366564613631363365363837353a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061313964356332396433346234643263333a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061336132363161396137356237636461663a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d766965772d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2263316365636265323332356663313734626266373835376265333738666538333361643066343838227d7d7d -->
