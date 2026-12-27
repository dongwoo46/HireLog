# 재리뷰 2회차: 추천 묶음 3 (1회차 지적을 고친 변경)

- 검토 커밋: 0481df5
- 앞 회차: docs/features/running/job-recommendation/review/recommend-ml3-panel.md
- 리뷰어 실행: ab58bd2bf54db0c02

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 1회차 지적을 고침 |
| 발견 | 3개 (🔴 0 · 🟡 0 · 🟢 3) |
| 머지 판정 | 가능 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| R1 | preprocess-pipeline/src/recommend/taste_apply.py:42 | FH6 | 매길 공고가 0건인 회차가 되돌림 장애를 해결로 닫음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 판정하지 않고 정상으로 돌려줌 | 코드 |
| R2 | hirelog-web/src/utils/recommendation.ts:170 | label:failure-or-absence-reported-as-value | 점수가 조금 움직여 가운데를 넘으면 근거 글이 뒤집힘 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 처음 쪽을 크게 움직였을 때만 적음 | 코드 |
| R3 | preprocess-pipeline/src/recommend/taste_apply.py:87 | label:failure-or-absence-reported-as-value | 벡터가 늦게 생긴 공고의 지원과 원문 열기가 그날 저장된 비중에 빠짐 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 평점 수로만 견줌. 다음 날 반영됨 | 코드 |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P1 | 고침 | LearnedTaste.kt:27, taste_model.py:376 |
| P2 | 고침 | LearnedTaste.kt:27 |
| P3 | 고침 | taste_apply.py:41 |
| P4 | 고침 | LearnedTaste.kt:34 |
| P5 | 고침 | scheduler.py:86 |
| P6 | 고침 | score_runner.py:160, score_repository.py:205 |
| P7 | 고침 | taste_repository.py:73 |
| P8 | 고침 | ml-recommendation.md:412 |
| P9 | 고침 | ml-recommendation.md:264 |
| P10 | 고침 | taste_apply.py:51 |
| P11 | 고침 | taste_apply.py:87 |
| P12 | 고침 | taste_apply.py:146, recommendation.ts:170 |
| P13 | 고침 | score_runner.py:195 |
| P14 | 고침 | taste_apply.py, score_runner.py, ml-recommendation.md:411 |

## 3. 범위 밖 (안 본 것)

- 리뷰어는 시험을 돌리지 않음. 운영 자료는 보지 않음

## 4. 처리

R1, R2 는 시험을 더해 같은 PR 에서 고침(독립 리뷰를 다시 받지 않음). R3 은 후속

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226162353862643262663534646230633032225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061623538626432626635346462306330323a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d6d6c332d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231663662323063663164663936333263653937633764353133386164363733396363333062326264227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2230343831646635303065653237396665373539616538623164633161646266643864663361363437227d7d7d -->
