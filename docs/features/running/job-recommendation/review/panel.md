# 합동 리뷰 1회차: job-recommendation 1단계

- 리뷰어 실행: a4db11d8d67171def · ab338f2bcc58abcd7 · cse_01BYf3hvscPPhYCCUxKzCueK
- 보안 렌즈 실행: a14a63ae8e6afe8f0
- 검토 커밋: 코드·정합성·보안 4bae2c4, QA 6d6edbf(클라우드)
- QA 후속·사소: QA 답이 적은 건수는 후속 9, 사소 2이지만 표 본문은 기록에서 잘려 읽지 못했다. QA 실행 로그의 시험 결과에서 8건(Q4~Q11)을 복원했고 등급은 이 표를 쓴 쪽이 매겼다. 나머지는 확인 못 함. 다음 회차 QA가 1단계 전체를 다시 본다
- 출처별 건수: 코드 9, 정합성 11, 보안 5, QA 11(막음 3, 로그에서 복원 8) = 36건. 겹친 3건을 합쳐 33건

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 원티드 새 공고를 LLM 없이 빠짐없이 저장하고, 실패를 장애로 알림 |
| 사람 요약 | 원티드 공고 자동 수집·저장과 장애 기록, 로그인 없는 MCP <br> preprocess-pipeline 수집기, hirelog-api 저장·장애, hirelog-mcp, 관리자 화면 |
| 발견 | 33개 (막음 7, 후속 17, 사소 9) |
| 위험(LLM) | high. 로그인 없이 공개되는 등록 경로와 공고를 영구히 잃는 경로를 다룸 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 | 처리 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Q1 | preprocess-pipeline/src/crawl/detail_runner.py:100 | QA | label:failure-or-absence-reported-as-value | 새 공고 상세가 모두 404여도 성공으로 끝나고 3회 뒤 영구 포기 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | python -m unittest tests.crawl_tests.test_missed_postings_e2e | QA | 고침 1c5a7f1 |
| Q2 | preprocess-pipeline/src/crawl/wanted_collector.py:247 | QA | label:failure-or-absence-reported-as-value | 추가 로딩 실패를 목록 끝으로 보아 새 공고가 영구 누락 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | python -m unittest tests.crawl_tests.test_missed_postings_e2e | QA | 고침 1c5a7f1 |
| Q3 | preprocess-pipeline/src/crawl/wanted_collector.py:261 | QA | label:failure-or-absence-reported-as-value | 스크롤 상한에 닿아도 로그뿐이고 다음 회차가 빈 구간을 읽지 않음 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | python -m unittest tests.crawl_tests.test_missed_postings_e2e | QA | 고침 1c5a7f1 |
| V1 | preprocess-pipeline/src/url/fetcher.py:40 | 보안 | label:missing-input-validation | 누구나 등록하는 URL로 내부 주소를 읽을 수 있음 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 보안 | 고침 39ed30b. 이미지 내려받기 경로(admin_router.py)가 남아 있어 추가로 고침 43f91cd |
| C1 | preprocess-pipeline/src/crawl/detail_runner.py:76 | 정확성 | FH6 | 공고 한 건의 예상 밖 값이 수집 회차 전체를 멈춤 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 코드+정합성 | 고침 ccd1b0d |
| C2 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/pipeline/LlmInvocationService.kt:12 | 표준 | CS28 | 호출자가 없는 LLM 서비스와 읽는 곳 없는 조회 2번 | 막음 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드 | 사용자가 받아들임. «삭제 안 함»(2026-12-26) |
| C3 | hirelog-web/src/pages/AdminJobSummaryRequestPage.tsx:49 | 표준 | CS28 | 열 수 없는 화면과 그 화면만 쓰는 LLM 등록 함수 | 막음 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드 | 사용자가 받아들임. «삭제 안 함»(2026-12-26) |
| P1 | preprocess-pipeline/src/crawl/candidate_repository.py:61 | 정확성 | label:failure-or-absence-reported-as-value | 읽기에 3번 실패한 공고를 영영 버림 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 ccd1b0d |
| C4 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobSummaryAdminService.kt:47 | 의도 | label:doc-claim-contradicts-code | 관리자 등록 API 3개가 Gemini를 부름 | 후속 | 성능·손해 | 기존 | 아니오 | 높음 | — | 코드+정합성 | 사용자가 받아들임. 설계서에 기록 6d6edbf |
| C5 | hirelog-api/src/main/kotlin/com/hirelog/api/incident/application/IncidentScheduler.kt:50 | 정확성 | AE21 | 수집 기록이 한 번도 없으면 알리지 않음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 코드+정합성 | 고침 b820394 |
| C6 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/recovery/StuckProcessingRecoveryScheduler.kt:161 | 정확성 | label:duplicated-logic-diverges | 200자 넘는 제목은 복구 경로에서 저장 실패 | 후속 | 버그·장애 | 기존 | 아니오 | 높음 | — | 코드 | 열림 |
| C7 | hirelog-mcp/src/server.ts:85 | 보안 | AE14 | 오류 응답에 내부 주소와 본문이 나감 | 후속 | 버그·장애 | 기존 | 아니오 | 중간 | — | 코드 | 고침 6d6edbf |
| C8 | hirelog-api/src/main/kotlin/com/hirelog/api/incident/infra/persistence/jpa/IncidentJpaAdapter.kt:16 | 표준 | label:rule-lives-in-prose-not-tool | 쓰기·조회 포트를 한 클래스가 구현하고 엔티티를 반환 | 후속 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 열림 |
| P4 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/WantedPostingMapper.kt:62 | 정확성 | label:doc-claim-contradicts-code | 혜택·복지 본문이 상세 화면과 MCP에 안 나옴 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 b820394. 화면 확인은 verify-result.md |
| P5 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/CrawlCandidateSubmitService.kt:89 | 의도 | label:doc-claim-contradicts-code | 재게시 판정에 제목을 포함해 설계와 다름 | 후속 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 6d6edbf. 사용자 결정 «새 공고로 저장»에 설계서를 맞춤 |
| P6 | preprocess-pipeline/src/crawl/tech_stack.py:16 | 정확성 | label:doc-claim-contradicts-code | 사전에 없는 기술을 후보로 모으지 않음 | 후속 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 | 열림 |
| P8 | hirelog-api/src/main/resources/db/migration/V15__add_crawl_candidate_detail.sql:4 | 정확성 | label:required-state-not-designed | job_snapshot의 플랫폼·공고 ID·UNIQUE와 확인 시각 컬럼이 없고 주 1회 재확인 담당 단계가 없음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | 정합성 | platform, external_id, UNIQUE는 고침 b820394. 확인·변경 시각은 설계서 2단계의 재확인과 함께 추가 |
| V2 | hirelog-mcp/src/server.ts:255 | 보안 | label:missing-input-validation | 외부인이 쓴 공고 본문을 외부 자료 표시 없이 AI에 전달 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | 보안 | 고침 7b8e946 |
| V3 | preprocess-pipeline/src/url/fetcher.py:53 | 보안 | LA19 | 등록 하루 상한, 응답 크기와 전체 시간 상한 없음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 중간 | — | 보안 | 고침 43f91cd(크기·시간), 7b8e946(하루 등록 한도) |
| V4 | hirelog-api/src/main/kotlin/com/hirelog/api/job/presentation/controller/dto/request/JobSummaryTextReq.kt:17 | 보안 | SC13 | 직접 입력 본문의 길이 상한 없음 | 사소 | 성능·손해 | 기존 | 아니오 | 높음 | — | 보안 | 고침(보안 사소 2건 커밋) |
| V5 | hirelog-mcp/src/rateLimit.ts:22 | 보안 | SC3 | 호출 제한 설정값이 잘못되면 제한이 꺼짐 | 사소 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 보안 | 고침 7b8e946 |
| P9 | preprocess-pipeline/src/crawl/wanted_collector.py:160 | 정확성 | label:failure-or-absence-reported-as-value | 대기 중 온 차단을 다음 페이지를 연 뒤에 확인 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 ccd1b0d. 마지막 공고 뒤에 온 차단은 열림 |
| P11 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/CrawlCandidateSubmitScheduler.kt:59 | 보안 | AE14 | 예외 메시지 원문을 last_error와 장애 상세에 저장 | 사소 | 동작 무관 | 이 변경 | 아니오 | 중간 | — | 정합성 | 고침(보안 사소 2건 커밋) |
| P10 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/intake/JdIntakePolicy.kt:102 | 정확성 | label:doc-claim-contradicts-code | core_text에 소개와 혜택이 빠져 설계와 다름 | 사소 | 동작 무관 | 기존 | 아니오 | 높음 | — | 정합성 | 열림. 기존 중복 판정에도 쓰는 함수라 설계 문구 수정 추천 |
| C9 | preprocess-pipeline/src/crawl/wanted_collector.py:30 | 표준 | C12 | 주석의 컬럼 이름이 틀리고 종결어미 주석이 있음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 컬럼 이름은 고침 ccd1b0d. 종결어미 주석은 열림 |
| Q4 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/WantedPostingMapper.kt:97 | 정확성 | label:failure-or-absence-reported-as-value | 마감일이나 게시일을 읽을 수 없으면 3번 실패 뒤 공고를 버림 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | ./gradlew test --tests '*WantedPostingMapperTest' | QA | 고침 12a6781 |
| Q5 | preprocess-pipeline/src/crawl/wanted_filter.py:14 | 정확성 | label:doc-claim-contradicts-code | 제목에 BE, Java, 데이터 엔지니어가 있어도 프론트·모바일 전담으로 제외 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | python -m unittest tests.crawl_tests.test_wanted_filter | QA | 고침 12a6781 |
| Q6 | preprocess-pipeline/src/url/public_proxy.py:59 | 보안 | label:missing-input-validation | IPv4를 담은 IPv6 주소와 사이트 로컬 주소를 공개 주소로 봄 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | python -m unittest tests.url_tests.test_public_proxy | QA | 고침 12a6781 |
| Q7 | preprocess-pipeline/src/url/public_proxy.py:91 | 정확성 | label:required-state-not-designed | 이름의 첫 주소에 연결할 수 없으면 다음 주소를 쓰지 않고 실패 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | python -m unittest tests.url_tests.test_public_proxy | QA | 고침 12a6781 |
| Q8 | hirelog-api/src/main/kotlin/com/hirelog/api/job/presentation/controller/dto/request/JobSummaryTextReq.kt:9 | 정확성 | label:missing-input-validation | 등록 회사명은 200자까지 받지만 저장 칸은 100자라 101자부터 저장 실패 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | ./gradlew test --tests '*JobSummaryRegisterReqTest' | QA | 고침 12a6781 |
| Q9 | preprocess-pipeline/src/url/public_proxy.py:78 | 정확성 | label:required-state-not-designed | 동시 연결 32건부터 중계기 대기열이 넘쳐 일부 요청 실패 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | python -m unittest tests.url_tests.test_public_proxy | QA | 고침 12a6781 |
| Q10 | preprocess-pipeline/src/url/public_proxy.py:166 | 정확성 | label:required-state-not-designed | 길이를 알리지 않는(chunked) HTTP 요청 본문을 중계하지 않음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 중간 | — | QA | 열림. 공고 읽기는 GET이라 지금 쓰는 경로가 없음 |
| Q11 | preprocess-pipeline/src/crawl/wanted_filter.py:98 | 정확성 | label:required-state-not-designed | 근무지 값이 «판교»나 «전국»이면 서울·경기 밖으로 제외 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | python -m unittest tests.crawl_tests.test_wanted_filter | QA | 고침 c2a77fd. 원티드가 이런 값을 주는지는 확인하지 못함 |

C2와 C3의 영향 칸은 리뷰어가 적은 설명(등록마다 버리는 조회 2번, 남아 있는 LLM 등록 호출)을 도구가 받는 값으로 옮긴 것이다.

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22eb8c80ed9994eab8b0eba19d20ebaabb20ecb0beec9d8c222c2266696c6573223a5b5d2c2272756e73223a5b226134646231316438643637313731646566222c226162333338663262636335386162636437222c226373655f3031425966336876736350506859434355784b7a4375654b225d2c2274617267657473223a5b5d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061346462313164386436373137316465663a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061623333386632626363353861626364373a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231633561376631386335633137313531626464646565323262656237393731333037646131303731227d7d7d -->
