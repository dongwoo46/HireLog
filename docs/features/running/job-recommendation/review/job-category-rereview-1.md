# 합동 리뷰 2회차(재확인): 마감 필터, 직무 고치기, 주 1회 재확인

- 리뷰어 실행: a930147c4422f5fa3 · a3bb1185da79097b7
- 검토 커밋: e30121e (고친 변경분 f1d85c3..e30121e)
- 새 막음 0건. 새 지적 2건(후속 1, 사소 1)
- Q6 의 409 응답과 Q8 은 이 회차 뒤에 고쳤고 독립 리뷰를 받지 않았다. 409 응답 시험과 색인 실패 시험으로 확인했다

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 1회차 지적의 수정 |
| 사람 요약 | 1회차 지적 20건의 수정 확인 <br> 수집기 재확인, API 반영 스케줄러, 마이그레이션, 공고 상세 화면 |
| 발견 | 2개 (후속 1, 사소 1) |
| 위험(LLM) | medium. 운영 테이블 변경과 본문 덮어쓰기를 다룸 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 | 처리 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| R1 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/PostingRecheckApplyScheduler.kt:57 | 정확성 | FH6 | 실패 처리 중에 난 예외를 잡지 않아 그 회차의 나머지 공고를 반영하지 않음. 10분 뒤 다시 시도됨 | 🟠 | 성능·손해 | 이번 수정 | 아니오 | 높음 | — | 코드+정합성(N1) | 고침. 시험 추가 |
| N2 | docs/features/running/job-recommendation/job-category.md:73 | 의도 | label:doc-claim-contradicts-code | 마감일 채우기를 V28 로 나눴는데 문서에 없음 | 🟡 | 동작 무관 | 이번 수정 | 아니오 | 높음 | — | 정합성 | 고침 |

## 2-1. 재리뷰: 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| S1 | 고침 | scheduler.py:70 이 재확인 대상도 봄. 시험 추가 |
| C2 | 고침 | V25, V26, V27 첫 줄에 잠금 대기 제한 5초 |
| Q1 | 고침 | recheck_repository.py 대상 조회에서 마감일 조건 삭제. 사용자 결정 |
| Q2 | 고침 | 사용자 결정대로 표시를 유지하고 job-category.md:57 문장을 맞춤 |
| Q3 | 고침 | PostingRecheckApplyService.kt:65 가 마감만 따로 반영 |
| Q4 | 고침 | PostingRecheckApplyService.kt:73 이 실패한 요청을 맨 뒤로 보냄 |
| Q5 | 고침 | content_hash.py 비교 항목에서 status 를 뺌 |
| Q6 | 고침 | 충돌을 장애로 남기지 않음(PostingRecheckApplyScheduler.kt:34). 409 응답은 회차 뒤에 ConcurrentEditExceptionHandler.kt 로 고침, 시험 추가 |
| S2 | 고침 | PositionClassifier.kt:33 에 내비게이션 추가. 시험 추가 |
| S4 | 고침 | PostingRecheckApplyService.kt:82 가 수집기의 확인 시각을 저장 |
| S5 | 고침 | run_report.py:297 이 3건 이상이면 RECHECK_FAILED |
| S7 | 고침 | job-category.md:47 에 대상 범위를 적음 |
| C1 | 고침 | 채우기를 V28 로 분리 |
| C3 | 고침 | JobSummaryDetailPage.tsx:523 이 jd 를 바꾸지 않음 |
| C5 | 고침 | run_report.py:316 이 저절로 닫지 않음 |
| Q7 | 고침 | PostingContentReader.kt:36 이 알던 마감일을 지킴 |
| Q8 | 고침 | 회차 뒤에 고침. 색인 준비 실패를 SEARCH_INDEX_INIT_FAILED 장애로 남기고 다음 시작에 성공하면 닫음. 시험 추가 |
| S6 | 고침 | job-category.md:35 에 재확인 뒤의 값을 적음 |
| C8 | 고침 | JobSummary.kt:36 주석에 직무를 더함 |

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22ec8ba4ed968920ec9eacec82acec9aa9222c2266696c6573223a5b5d2c2272756e73223a5b226139333031343763343432326635666133222c226133626231313835646137393039376237225d2c2274617267657473223a5b5d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d63617465676f72792d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2265333031323165656134663663363863336366643931396634313730643938386363663736396362227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2265333031323165656134663663363863336366643931396634313730643938386363663736396362227d7d7d -->
