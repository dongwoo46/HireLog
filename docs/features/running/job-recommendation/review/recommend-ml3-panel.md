# 합동 리뷰 1회차: 추천 묶음 3

- 검토 커밋: 9a314fc (origin/develop 6f66ee5 대비)
- 리뷰어 실행: a01cca10a5f705f21 · aa132bd5c130d0fb7 · a253d415417c28e81

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 별점에서 취향과 비중을 배우고, 배우기 전보다 못 맞히면 되돌림 |
| 위험(LLM) | medium. 순위 계산, 스케줄러, 개인 자료 테이블이 함께 바뀜 |
| 발견 | 14개 (🔴 4 · 🟡 5 · 🟢 5). 겹친 것을 합치기 전 22개(코드 7, 정합성 7, QA 8) |
| 머지 판정 | 불가. P1~P4 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| P1 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/LearnedTaste.kt:24 | label:missing-input-validation | 배운 비중을 더한 값이 모두 0 이하면 0으로 나눠 목록과 비중 화면이 막힘 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 시작 점수와 정반대로 매기는 회원에서 재현 | QA |
| P2 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/LearnedTaste.kt:24 | label:doc-claim-contradicts-code | 비중을 0으로 바꿔도 앞서 배운 비중이 다음 계산까지 더해짐 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 0은 보지 않겠다는 뜻 | 코드+정합성+QA |
| P3 | preprocess-pipeline/src/recommend/taste_apply.py:43 | label:missing-input-validation | 벡터가 있는 공고가 0건이면 평점을 남긴 회원의 계산이 실패 (판정 갈림: 코드 🔴 · QA 🟢) | 🔴 | 버그·장애 | 이 변경 | 예 | 첫 배포 직후 10분 회차가 먼저 돌 수 있음 | 코드+QA |
| P4 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/LearnedTaste.kt:31 | label:doc-claim-contradicts-code | 되돌린 상태면 강추의 예상 별점 조건을 건너뜀 | 🔴 | 성능·손해 | 이 변경 | 아니오 | 설계에 예외가 없음 | 정합성 |
| P5 | preprocess-pipeline/src/recommend/scheduler.py:80 | label:precondition-check-missing | 앞 계산이 40분을 넘기면 그 시간의 벡터 계산이 빠짐 (판정 갈림: 코드·정합성 🟡 · QA 🟢) | 🟡 | 성능·손해 | 이 변경 | 아니오 | 정확히 40분일 때만 모두 계산 | 코드+정합성+QA |
| P6 | preprocess-pipeline/src/recommend/score_runner.py:159 | DA3 | 옛 자료로 낸 점수에 새 표시가 붙어 새 평점이 최대 한 시간 늦게 반영됨 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 표시를 나중에 읽고, 겹친 회차를 확인하지 않음 | 코드 |
| P7 | preprocess-pipeline/src/recommend/taste_repository.py:68 | label:redundant-work-per-item | 모델 판이 다른 파일을 올린 회원이 있으면 10분마다 헛계산 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 감지와 계산의 대상 회원이 다름 | 코드+QA |
| P8 | preprocess-pipeline/src/recommend/taste_check.py:72 | label:doc-claim-contradicts-code | 다음 평점이 아니라 다음 묶음을 맞히는데 문서에 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 설계 9절 | 정합성 |
| P9 | preprocess-pipeline/src/recommend/score_repository.py:237 | label:doc-claim-contradicts-code | 모르는 정도도 새 행을 만드는데 문서에 없음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 저장량을 잘못 가늠함 | 정합성 |
| P10 | preprocess-pipeline/src/recommend/taste_apply.py:66 | label:metric-measures-wrong-scope | 학습에 쓰지 못한 평점까지 세어 화면과 강추 조건에 씀 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 학습은 벡터가 있는 공고만 셈 | 정합성+QA |
| P11 | preprocess-pipeline/src/recommend/taste_apply.py:50 | label:failure-or-absence-reported-as-value | 벡터가 늦게 생긴 공고의 평점을 그날 비중에 반영하지 않음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 같은 자료로 판정 | QA |
| P12 | hirelog-web/src/utils/recommendation.ts:170 | label:failure-or-absence-reported-as-value | 반올림한 값을 빼서 근거 글이 뒤집힘 | 🟢 | 동작 무관 | 이 변경 | 아니오 | «비슷함» 이 «다름» 으로 보임 | QA |
| P13 | preprocess-pipeline/src/recommend/score_runner.py:222 | FH6 | 계산하지 못한 회차가 되돌림 장애를 해결로 닫음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 판정하지 못한 것을 정상으로 봄 | 코드 |
| P14 | preprocess-pipeline/src/recommend/taste_apply.py:33 | CS8 | 함수가 40줄을 넘고, 회사 단계를 공고 하나로 배우는 것이 문서에 없음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | apply_taste, judge_scores | 코드+정합성 |

## 3. 범위 밖 (안 본 것)

- MCP 본문은 바꾸지 않아 보지 않음
- 운영에서 점수 계산이 10분을 넘는지, 실제 평점으로 P1 이 얼마나 나는지는 모름

## 4. 처리

P1~P14 를 모두 같은 PR 에서 고침. 배워도 정한 비중의 4분의 1은 남겨 P1 과 한 카테고리로 쏠리는 일을 함께 막음

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226130316363613130613566373035663231222c226161313332626435633133306430666237222c226132353364343135343137633238653831225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061303163636131306135663730356632313a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061613133326264356331333064306662373a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061323533643431353431376332386538313a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d6d6c332d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231663662323063663164663936333263653937633764353133386164363733396363333062326264227d7d7d -->
