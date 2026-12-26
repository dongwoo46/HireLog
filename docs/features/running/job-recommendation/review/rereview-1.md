# 합동 리뷰 2회차: job-recommendation 1단계

- 리뷰어 실행: cse_01BYf3hwuABCoyYkUY6RxAVw · cse_01BYf3hzuoxhXrzvw8eVYZYZ · cse_01BYf3hxZEeFrnt53kSV75bH
- 검토 커밋: 1f323be (코드·보안, 정합성, QA 모두 클라우드)
- 대상: `1c5a7f1^..1f323be`, 본 파일 63/63(코드·보안, 정합성). QA는 1단계 전체
- QA 판정: 불합격. 막음 2건. 고친 것 재현 21건 중 닫힘 20, 안 닫힘 1(V3)
- 출처별 건수: 코드·보안 7, 정합성 7, QA 25 = 39건. 겹친 5건을 합쳐 34건. 이 가운데 1건은 안 고친 상태라 공개 문서에서 뺐고 표는 33건
- ID: R = 코드·보안, S = 정합성, T = QA
- 처리 칸은 검토 커밋 뒤의 수정이다. 수정 확인은 다음 회차 독립 리뷰가 한다

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 원티드 새 공고를 LLM 없이 빠짐없이 저장하고, 실패를 장애로 알림 |
| 사람 요약 | 원티드 공고 자동 수집·저장과 장애 기록, 로그인 없는 MCP <br> preprocess-pipeline 수집기와 등록 읽기, hirelog-api 저장·장애, hirelog-mcp |
| 발견 | 33개 |
| 위험(LLM) | high. 로그인 없이 공개되는 등록 경로와 공고를 영구히 잃는 경로를 다룸 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 | 처리 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| R1 | preprocess-pipeline/src/url/fetcher.py:25 | 보안 | LA19 | 3xx 본문을 상한 없이 풀어 읽어 10MB 상한을 지남 | 막음 | 버그·장애 | 이번 수정 | 아니오 | 높음 | — | 코드 | 고침 |
| R5 | preprocess-pipeline/src/crawl/list_pages.py:39 | QA | label:failure-or-absence-reported-as-value | 다음 쪽 요청이 안 나가거나 빈 200이면 «목록 끝»으로 보아 새 공고가 영구 누락(S2, T2) | 막음 | 버그·장애 | 이번 수정 | 아니오 | 높음 | python -m unittest tests.crawl_tests.test_wanted_collector | 코드+정합성+QA | 고침 |
| S1 | preprocess-pipeline/src/preprocess/worker/pipeline/canonical_section_pipeline.py:108 | 정확성 | label:failure-or-absence-reported-as-value | 등록 본문이 줄 수 상한 뒤로 버려지고 혜택이 저장되지 않음 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침. V21 `additional_info` |
| T1 | hirelog-mcp/src/http.ts:25 | QA | label:missing-input-validation | `Content-Type`을 바꾸면 등록 한도와 묶음 차단이 우회됨 | 막음 | 성능·손해 | 이 변경 | 아니오 | 높음 | npm test (hirelog-mcp) | QA | 고침. JSON이 아니면 415 |
| R2 | preprocess-pipeline/src/preprocess/worker/pipeline/url_pipeline.py:57 | 보안 | LA19 | 크기 초과를 브라우저로 다시 읽고 브라우저 경로는 압축 해제 크기 상한이 없음(T3) | 후속 | 성능·손해 | 이번 수정 | 아니오 | 높음 | — | 코드+QA | 고침. 사람인 정적 읽기의 다음 주소 재시도는 읽기 성공 경로라 유지 |
| R3 | preprocess-pipeline/src/url/playwright_fetcher.py:115 | 보안 | label:missing-input-validation | http·https가 아닌 주소로 서버 파일을 읽음(관리자 경로) | 후속 | 버그·장애 | 기존 | 아니오 | 높음 | — | 코드 | 고침 |
| R4 | preprocess-pipeline/src/url/playwright_fetcher.py:101 | 보안 | label:missing-input-validation | WebRTC UDP가 중계기를 건너뜀 | 후속 | 버그·장애 | 이번 수정 | 아니오 | 중간 | — | 코드 | 고침 |
| R6 | preprocess-pipeline/src/crawl/candidate_repository.py:61 | 정확성 | label:failure-or-absence-reported-as-value | 다른 실패와 404를 같이 세어 한 번의 404로 공고를 포기(S4) | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 코드+정합성 | 고침. V20 `gone_count` |
| R7 | hirelog-api/src/main/kotlin/com/hirelog/api/incident/application/IncidentScheduler.kt:65 | 정확성 | label:required-state-not-designed | 실행 기록이 없을 때 14시간을 서버 시작부터 세어 재배포가 잦으면 알림이 밀림(T24) | 사소 | 버그·장애 | 이번 수정 | 아니오 | 높음 | — | 코드+QA | 사용자가 받아들임(2026-12-26) |
| S3 | preprocess-pipeline/src/crawl/wanted_filter.py:14 | 정확성 | label:doc-claim-contradicts-code | 제목에 java·spring이 있으면 프론트·모바일 전담도 통과 | 후속 | 동작 무관 | 이번 수정 | 아니오 | 높음 | — | 정합성 | 열림. 더 저장하는 쪽이라 공고를 잃지 않음 |
| S5 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/payload/JobSummaryOutboxPayload.kt:41 | 정확성 | label:doc-claim-contradicts-code | 혜택과 그 밖의 안내가 검색 색인에 없음 | 사소 | 동작 무관 | 이번 수정 | 아니오 | 중간 | — | 정합성 | 열림 |
| S6 | docs/features/running/job-recommendation/design.md:140 | 표준 | label:stale-doc-after-change | 상태 문서와 설계 문구가 코드와 다름 | 사소 | 동작 무관 | 이번 수정 | 아니오 | 높음 | — | 정합성 | 고침 |
| S7 | docs/features/running/job-recommendation/design.md:77 | 표준 | label:required-state-not-designed | API를 되돌리는 절차가 없음 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | 정합성 | 고침. 설계서에 배포와 되돌리기 추가 |
| T4 | preprocess-pipeline/src/url/playwright_fetcher.py:78 | QA | LA19 | 스크립트가 끝나지 않는 페이지에서 읽기가 영원히 멈춤 | 후속 | 버그·장애 | 기존 | 아니오 | 높음 | python -m unittest tests.url_tests.test_public_proxy | QA | 고침. 240초에서 끊음 |
| T5 | preprocess-pipeline/src/crawl/main.py:186 | QA | label:required-state-not-designed | 목록 하나를 못 열면 나머지 목록과 상세 수집이 모두 멈춤 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | python -m unittest tests.crawl_tests.test_main | QA | 고침 |
| T6 | preprocess-pipeline/src/crawl/run_report.py:180 | QA | label:failure-or-absence-reported-as-value | 실패한 공고를 다시 열지 못한 회차가 상세 실패 장애를 자동 해결 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| T7 | hirelog-api/src/main/kotlin/com/hirelog/api/common/utils/Normalizer.kt:32 | QA | label:falsy-or-empty-value-mishandled | 한글·영문·숫자가 없는 회사명이 서로 합쳐짐 | 후속 | 버그·장애 | 기존 | 아니오 | 높음 | — | QA | 열림 |
| T8 | hirelog-api/src/main/kotlin/com/hirelog/api/incident/infra/persistence/jpa/SystemIncidentJpaRepository.kt:28 | QA | label:ledger-row-duplicated-or-mis-keyed | 저장 실패 장애가 한 행에 덮어써져 먼저 버린 공고가 안 보임 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| T9 | hirelog-api/src/main/kotlin/com/hirelog/api/job/domain/model/CrawlCandidate.kt:59 | QA | label:required-state-not-designed | 일시 장애여도 3번 실패면 FAILED이고 다시 넣을 수단이 없음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림. 원본은 남고 장애로 기록됨 |
| T10 | preprocess-pipeline/src/crawl/wanted_filter.py:14 | QA | label:failure-or-absence-reported-as-value | 백엔드 겸업 표기를 못 알아봐 공고를 제외 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | python -m unittest tests.crawl_tests.test_wanted_filter | QA | 고침 |
| T11 | preprocess-pipeline/src/crawl/run_report.py:155 | QA | label:failure-or-absence-reported-as-value | 못 읽은 카드가 아래로 밀리면 장애가 자동 해결됨 | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| T12 | preprocess-pipeline/src/crawl/run_report.py:186 | QA | label:trigger-classifier-misfire | 내려간 공고 1건만 있는 회차도 주소 변경 장애를 올림 | 사소 | 동작 무관 | 이번 수정 | 아니오 | 높음 | — | QA | 열림 |
| T13 | preprocess-pipeline/src/crawl/detail_runner.py:109 | QA | label:required-state-not-designed | 목록에 있던 공고가 404 3회면 장애 없이 FAILED | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림. 설계와는 일치 |
| T14 | preprocess-pipeline/src/crawl/detail_runner.py:98 | QA | label:missing-input-validation | 본문이나 오류 메시지에 NUL이 있으면 회차가 중단 | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| T15 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/WantedPostingMapper.kt:146 | QA | label:missing-input-validation | 경력 숫자를 못 읽으면 공고 전체가 실패하고 음수는 그대로 저장 | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| T16 | preprocess-pipeline/src/url/public_proxy.py:26 | QA | label:missing-input-validation | 5f00::/16을 공개 주소로 판정 | 사소 | 버그·장애 | 이번 수정 | 아니오 | 높음 | python -m unittest tests.url_tests.test_public_proxy | QA | 고침 |
| T17 | hirelog-api/src/main/kotlin/com/hirelog/api/brand/application/BrandWriteService.kt:62 | QA | label:concurrent-write-conflict | 같은 새 회사를 동시에 만들면 한 건이 실패 | 사소 | 버그·장애 | 기존 | 아니오 | 높음 | — | QA | 열림. 다음 회차 재시도로 저장 |
| T18 | hirelog-mcp/src/http.ts:30 | QA | label:missing-input-validation | 값이 빠진 등록 호출도 공용 한도를 소모 | 사소 | 성능·손해 | 이 변경 | 아니오 | 높음 | npm test (hirelog-mcp) | QA | 고침 |
| T19 | hirelog-mcp/src/rateLimit.ts:38 | QA | label:doc-claim-contradicts-code | 하루 한도의 고정 창 경계에서 두 배가 통과 | 사소 | 성능·손해 | 이번 수정 | 아니오 | 높음 | npm test (hirelog-mcp) | QA | 고침. 이동 창 |
| T20 | hirelog-mcp/src/rateLimit.ts:11 | QA | label:missing-input-validation | 프록시가 없으면 주소 헤더로 읽기 한도를 피함 | 사소 | 성능·손해 | 이 변경 | 아니오 | 중간 | npm test (hirelog-mcp) | QA | 고침 |
| T21 | preprocess-pipeline/src/crawl/main.py:190 | QA | label:trigger-classifier-misfire | 공고가 정말 0건인 목록도 매번 실패로 판정 | 사소 | 동작 무관 | 이 변경 | 아니오 | 중간 | — | QA | 열림 |
| T22 | hirelog-api/src/main/kotlin/com/hirelog/api/incident/application/IncidentScheduler.kt:38 | QA | label:error-swallowed-silently | 장애 메일 발송이 실패해도 다시 보내지 않음 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | QA | 열림. 사이트 알림은 남음 |
| T23 | preprocess-pipeline/src/crawl/run_report.py:100 | QA | label:failure-or-absence-reported-as-value | 차단으로 끝난 회차가 열린 수집 오류 장애를 자동 해결 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | QA | 열림 |

## 2-1. 재리뷰: 지난 지적 판정

검토 커밋 1f323be 기준의 리뷰어 판정이다.

| 지난 ID | 판정 | 근거 |
|---|---|---|
| Q1 | 고침 | 코드·보안, 정합성, QA 모두 닫힘. detail_runner.py:74 |
| Q2 | 고침 | 추가 로딩 실패는 닫힘. 빈 200과 요청 중단은 R5 |
| Q3 | 고침 | main.py:168, run_repository.py:77 |
| V1 | 고침 | public_proxy.py:59, fetcher.py:21. QA 우회 시도에서 내부 접속 0 |
| C1 | 고침 | detail_runner.py:30 |
| C2 | 수용 | 사용자 «삭제 안 함»(2026-12-26) |
| C3 | 수용 | 사용자 «삭제 안 함»(2026-12-26) |
| P1 | 고침 | candidate_repository.py:35 |
| C5 | 고침 | IncidentScheduler.kt:52. 한계는 R7 |
| P4 | 고침 | JobSummaryJpaQueryDslRepositoryImpl.kt:156 |
| P8 | 고침 | V18 |
| V2 | 고침 | server.ts:15 |
| V3 | 안 고침 | 크기 상한이 3xx 본문에서 뚫리고(R1) 하루 한도가 우회됨(T1) |
| V5 | 고침 | rateLimit.ts:17 |
| Q4 | 고침 | WantedPostingMapper.kt:96 |
| Q5 | 고침 | wanted_filter.py:14. 반대쪽 부작용은 S3 |
| Q6 | 고침 | public_proxy.py:59 |
| Q7 | 고침 | public_proxy.py:91 |
| Q8 | 고침 | JobSummaryTextReq.kt:9 |
| Q9 | 고침 | public_proxy.py:78. 동시 100건 성공 |
| Q11 | 고침 | wanted_filter.py:8 |

## 3. 확인 못 한 것

- 실제 원티드 응답과 화면, 운영 서버·DB·환경변수, 실제 메일 발송
- 코드·보안, 정합성 리뷰어는 전체 시험을 돌리지 못함

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22eb8c80ed9994eab8b0eba19d20ebaabb20ecb0beec9d8c222c2266696c6573223a5b5d2c2272756e73223a5b226373655f3031425966336877754142436f79596b5559365278415677222c226373655f303142596633687a756f786858727a7677386556595a595a222c226373655f30314259663368785a456546726e7435336b535637356248225d2c2274617267657473223a5b5d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231633561376631386335633137313531626464646565323262656237393731333037646131303731227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231663332336265353238623831643735613662633433616138373765396664333832366265633637227d7d7d -->
