# 합동 리뷰 3회차(재확인): job-recommendation 1단계

- 리뷰어 실행: cse_01BYf3hzdzCweq23iw1meq1n · cse_01BYf3hzS6adC7eDzbFh3beF · cse_01BYf3hwRVYJCGexpjriGkCJ
- 검토 커밋: 7012391 (코드·보안, 정합성, QA 모두 클라우드)
- 대상: 2회차 지적을 고친 변경분
- 새 막음 0건. 새 지적 5건(후속 2, 사소 3)
- ID: S = 정합성, T = QA
- 처리 칸은 검토 커밋 뒤의 수정이다. 이 수정은 독립 리뷰를 받지 않는다(사용자 결정 2026-12-26). 고치기 전 실패하는 시험과 전체 시험(`test-evidence.md`)으로 확인했다

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 원티드 새 공고를 LLM 없이 빠짐없이 저장하고, 실패를 장애로 알림 |
| 사람 요약 | 2회차 지적 수정의 재확인 <br> preprocess-pipeline 수집기와 등록 읽기, hirelog-api 저장·장애, hirelog-mcp |
| 발견 | 5개 (후속 2, 사소 3) |
| 위험(LLM) | high. 로그인 없이 공개되는 등록 경로와 공고를 영구히 잃는 경로를 다룸 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 | 처리 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| T26 | preprocess-pipeline/src/preprocess/worker/pipeline/canonical_section_pipeline.py:88 | QA | LA19 | 줄 수 상한을 없애 본문이 1MB를 넘는 URL 등록이 Kafka 발행에서 실패 | 후속 | 버그·장애 | 이번 수정 | 예 | 높음 | python -m unittest tests.preprocess_tests.test_url_worker_message_size | QA | 고침. 500,000바이트를 넘으면 실패로 끝냄 |
| S8 | docs/features/running/job-recommendation/design.md:412 | 정확성 | label:required-state-not-designed | API를 되돌리면 남은 PENDING 후보가 LLM으로 감 | 후속 | 성능·손해 | 이번 수정 | 아니오 | 높음 | — | 정합성 | 고침. 되돌리기 절차에 후보 처리 추가 |
| S9 | docs/features/running/job-recommendation/design.md:411 | 표준 | label:doc-claim-contradicts-code | 배포 순서 설명이 코드와 다름 | 사소 | 동작 무관 | 이번 수정 | 아니오 | 높음 | — | 정합성 | 고침 |
| S10 | hirelog-api/src/main/resources/db/migration/V20__add_crawl_candidate_gone_count.sql:2 | 표준 | label:doc-claim-contradicts-code | `gone_count`가 NOT NULL이라 «추가 컬럼은 NULL 허용»과 다름 | 사소 | 동작 무관 | 이번 수정 | 아니오 | 높음 | — | 정합성 | 고침. 설계 문구를 맞춤 |
| S11 | preprocess-pipeline/src/url/fetchers/saramin_playwright_fetcher.py:254 | 정확성 | label:error-swallowed-silently | 사람인 frame 읽기가 크기 초과 예외를 삼킴 | 사소 | 버그·장애 | 이번 수정 | 아니오 | 높음 | python -m unittest tests.url_tests.test_body_size_guard | 정합성 | 고침 |

## 2-1. 재리뷰: 지난 지적 판정

검토 커밋 7012391 기준이다.

| 지난 ID | 판정 | 근거 |
|---|---|---|
| R1 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| R2 | 수용 | 리뷰어 판정은 «일부 안 고침». 크기 측정 지적은 검토 커밋 뒤 고침(`test_body_size_guard`). 남은 부분은 사용자 «알고 넘김»(2026-12-26)이고 상세는 공개 문서에서 뺌 |
| R3 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| R4 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| R5 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| R6 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| R7 | 수용 | 사용자가 받아들임(2026-12-26, 2회차) |
| S1 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| S6 | 고침 | 정합성 닫힘 |
| S7 | 고침 | 정합성 닫힘. 남은 문구는 S8 |
| T1 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T4 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T5 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T10 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T16 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T18 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T19 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| T20 | 고침 | 코드·보안, 정합성, QA 모두 닫힘 |
| V3 | 고침 | QA 닫힘 |

## 3. 확인 못 한 것

- 실제 원티드 응답과 화면, 운영 서버·DB·환경변수, 실제 메일 발송
- S9의 리뷰어 원문 상세는 실행 기록에서 잘려 제목만 확인

<!-- devkit:reviewed-head 70123913560c854c93dae490deb886aafd24a687 -->

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22eb8c80ed9994eab8b0eba19d20ebaabb20ecb0beec9d8c222c2266696c6573223a5b5d2c2272756e73223a5b226373655f303142596633687a647a4377657132336977316d6571316e222c226373655f303142596633687a53366164433765447a62466833626546222c226373655f30314259663368775256594a43476578706a7269476b434a225d2c2274617267657473223a5b5d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231633561376631386335633137313531626464646565323262656237393731333037646131303731227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231663332336265353238623831643735613662633433616138373765396664333832366265633637227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2237303132333931333536306338353463393364616534393064656238383661616664323461363837227d7d7d -->
