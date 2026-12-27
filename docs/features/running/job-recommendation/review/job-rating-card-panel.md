# 합동 리뷰 1회차: 공고 평점, 저장 4단계, 카드와 필터

- 리뷰어 실행: afe3245611730e1ce · a3f5dfaf81d411e11 · a17f100664cd82f25
- 검토 커밋: 38c7410 (origin/develop 대비)
- 출처별 건수: 코드 11, 정합성 18, QA 13 = 42건. 겹친 것을 합쳐 32건
- 시험: API 836개, 수집기 368개, 웹 35개 통과(데스크탑, 같은 커밋)

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 목록만 보고 볼 만한 공고인지 판단하고 그 자리에서 평점과 관심 단계를 남김 |
| 사람 요약 | 공고 목록 카드에 회사 정보와 판단 근거를 싣고, 평점, 회사 관심 4단계, 새 필터를 더함 <br> API 의 relation, job, company 패키지, DB V30~V35, 검색 색인, 웹 목록과 프로필, 수집기의 회사 제외 |
| 발견 | 32개 (막음 11, 후속 14, 사소 7) |
| 위험(LLM) | high. 마이그레이션 6개, 회원별 값, 검색 결과를 가리는 조건, 수집 중지가 한 변경에 함께 있음 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence | 재현 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| P1 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/PostingConditionClauses.kt:30 | 정확성 | label:doc-claim-contradicts-code | «6년 이상» 필터가 6년으로만 찾아 최소 7년 이상을 요구하는 공고가 빠짐 | 막음 | 버그·장애 | 이 변경 | 아니오 | 7년차 이상이 지원할 공고를 못 봄 | 높음 | 실제 색인에서 years=6 이면 7년 이상, 10~15년 공고가 빠짐 | 코드(C-01)+정합성(R-12 후속)+QA(2) |
| P2 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/PostingConditionClauses.kt:70 | 정확성 | label:falsy-or-empty-value-mishandled | 내 기술이 비었는데 «내 기술과 3개 이상 겹침»을 켜면 조건 없는 bool 이 되어 전체 공고가 나옴 | 막음 | 버그·장애 | 이 변경 | 아니오 | 거르지 않은 목록을 거른 것처럼 보임 | 중간 | 내 기술 없이 matchesMySkills=true. 엔진에서 돌려 보지는 않음 | 코드(C-02)+정합성(R-03) |
| P3 | hirelog-web/src/store/companyInterestStore.ts:11 | 표준 | FE13 | 관심 단계를 전역 저장소에 두고 비우지 않아 계정을 바꾸면 앞 회원의 단계가 보이고, 서버의 새 값도 가림 | 막음 | 버그·장애 | 이 변경 | 아니오 | 본인만 봐야 할 값이 다음 회원에게 보임 | 높음 | 같은 탭에서 로그아웃 뒤 다른 계정으로 로그인 | 코드(C-03)+QA(13 사소) |
| P4 | hirelog-api/src/main/kotlin/com/hirelog/api/relation/application/memberjobsummary/JobSaveWriteService.kt:63 | QA | DA10 | 같은 회사의 다른 공고 요청이 겹치면 제외가 사라지거나 저장한 공고 없이 단계만 남음 | 막음 | 버그·장애 | 이 변경 | 아니오 | 오류 없이 단계가 틀어지고, 관리자면 수집 제외도 풀림 | 높음 | A 제외와 B 저장 해제를 동시에 보냄. 50번 중 50번 | QA(1)+코드(C-07 후속) |
| P5 | hirelog-web/src/utils/jobCard.ts:44 | 정합성 | label:failure-or-absence-reported-as-value | 저장 목록 응답에 마감 값이 없어 «내 공고»에서 마감된 공고도 «상시채용»으로 나옴 | 막음 | 버그·장애 | 이 변경 | 아니오 | 저장한 공고의 마감을 놓침 | 높음 | 마감일 있는 공고를 저장하고 «내 공고»를 엶 | 정합성(R-01) |
| P6 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobCardReader.kt:61 | 정합성 | label:doc-claim-contradicts-code | 내 «지금 회사»를 읽다 실패하면 공고 목록 전체가 실패 | 막음 | 버그·장애 | 이 변경 | 아니오 | 설계 4절은 회사 정보를 못 읽어도 목록을 연다고 정함 | 높음 | findById 가 예외를 던지게 하고 attach 호출 | 정합성(R-02)+코드(C-05 후속) |
| P7 | hirelog-web/src/components/jobs/JobCardSections.tsx:128 | 정합성 | label:doc-claim-contradicts-code | 내 기준을 안 적었을 때의 «내 기준 적기» 안내가 없음 | 막음 | 성능·손해 | 이 변경 | 아니오 | 판단 줄이 왜 없는지 알 수 없음 | 높음 | 내 기준 없이 목록을 엶 | 정합성(R-04)+코드(C-09 후속) |
| P8 | hirelog-web/src/components/jobs/JobFilterPanel.tsx:232 | 정합성 | label:doc-claim-contradicts-code | 설계의 «내 연차에 맞음» 필터가 없음 | 막음 | 성능·손해 | 이 변경 | 아니오 | 설계 표의 값 하나를 못 씀 | 높음 | 필터에서 찾을 수 없음 | 정합성(R-05) |
| P9 | hirelog-web/src/components/profile/SkillField.tsx:15 | 정합성 | label:doc-claim-contradicts-code | 내 기술 후보가 저장하거나 지원한 공고가 아니라 전체 공고에서 나옴 | 막음 | 성능·손해 | 이 변경 | 아니오 | 내 이력과 무관한 후보라 하나씩 찾아야 함 | 높음 | 저장 공고가 다른 두 회원의 후보가 같음 | 정합성(R-06) |
| P10 | hirelog-api/src/main/kotlin/com/hirelog/api/relation/application/jobevent/JobEventContext.kt:8 | 정합성 | label:doc-claim-contradicts-code | 행동 기록에 화면 값이 없고 /jd 목록 밖에서 보거나 연 공고가 빠짐 | 막음 | 성능·손해 | 이 변경 | 아니오 | 지나간 뒤에 만들 수 없는 학습 자료 | 높음 | /jd/rate 에서 상세를 연 뒤 member_job_event 확인 | 정합성(R-07) |
| P11 | preprocess-pipeline/src/crawl/content_hash.py:8 | 정합성 | label:doc-claim-contradicts-code | 변경 비교에 is_remote_work 가 없어 원격 여부만 바뀌면 옛 값이 남음 | 막음 | 성능·손해 | 이 변경 | 아니오 | «원격 가능» 표시와 필터가 틀린 채 남음 | 높음 | is_remote_work 만 다른 두 payload 의 해시가 같음 | 정합성(R-08) |
| P12 | hirelog-web/src/pages/JobSummaryListPage.tsx:120 | 정합성 | label:doc-claim-contradicts-code | 휴대폰 필터가 전체 화면이 아니라 가운데 창으로 열림 | 후속 | 성능·손해 | 이 변경 | 아니오 | 고르는 자리가 좁음 | 높음 | 360px 에서 «필터» | 정합성(R-09) |
| P13 | hirelog-web/src/components/jobs/JobResults.tsx:33 | 정합성 | label:doc-claim-contradicts-code | 768px 에서 카드가 2열 | 후속 | 성능·손해 | 이 변경 | 아니오 | 설계는 768px 이하 1열 | 높음 | 창 너비 768px | 정합성(R-10) |
| P14 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobJudge.kt:46 | 정합성 | label:duplicated-logic-diverges | 회사 정보가 없는 공고의 도메인을 «원하는 회사인가»에서 안 씀 | 후속 | 성능·손해 | 이 변경 | 아니오 | 도메인이 보여도 판단 줄이 없음 | 높음 | 핀테크로 직접 등록한 공고 | 정합성(R-11) |
| P15 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryOpenSearchQuery.kt:485 | 정합성 | label:doc-claim-contradicts-code | 기술 후보가 자주 나오는 순서가 아니라 최근 공고 순서 | 후속 | 성능·손해 | 이 변경 | 아니오 | 드문 기술이 먼저 보임 | 높음 | 검색어 없이 tech-stacks 호출 | 정합성(R-13) |
| P16 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyBriefReader.kt:54 | 근본성 | label:duplicated-logic-diverges | 원티드 매출이 가장 최근이면 카드 매출과 증가율의 출처가 다름 | 후속 | 성능·손해 | 이 변경 | 아니오 | 서로 다른 매출을 가리킴 | 중간 | 원티드 기준일이 금융위보다 늦은 회사 | 코드(C-10)+정합성(R-14) |
| P17 | hirelog-web/src/hooks/useJobSearch.ts:93 | QA | label:concurrent-write-conflict | 옛 조건의 응답을 커서로만 가려 첫 쪽 끝이 같으면 옛 공고가 섞임 | 후속 | 성능·손해 | 기존 | 아니오 | 조건에 안 맞는 공고가 보임 | 높음 | 두 조건의 첫 쪽이 [1,2] 로 같을 때 옛 둘째 쪽이 늦게 옴 | QA(5)+코드(C-04) |
| P18 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyInfoJdbcQuery.kt:55 | 성능 | DA21 | 회사 번호로 공고를 찾는 조회를 받쳐 주는 색인이 없음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 제외를 쓰는 회원의 목록이 느려짐 | 중간 | 실행 계획은 재지 않음 | 코드(C-06) |
| P19 | hirelog-web/src/components/jobs/filterLabels.ts:57 | 정확성 | label:doc-claim-contradicts-code | 옛 주소의 단일 조건이 고른 조건 목록에 안 나옴 | 후속 | 성능·손해 | 이 변경 | 아니오 | 왜 걸러졌는지 안 보이고 지울 수 없음 | 높음 | /jd?careerTypes=NEW | 코드(C-08)+정합성(R-16) |
| P20 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/PostingIdResolver.kt:68 | 정확성 | label:doc-claim-contradicts-code | 도메인 조건에 회사 도메인이 정해진 공고도 공고에 적힌 도메인으로 더함 | 후속 | 성능·손해 | 이 변경 | 아니오 | 헬스케어를 골랐는데 핀테크 카드가 나옴 | 중간 | 회사 도메인과 공고 도메인이 다른 공고 | 코드(C-11) |
| P21 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/PostingConditionClauses.kt:26 | QA | label:doc-claim-contradicts-code | «상시채용»과 «마감 임박순»을 함께 고르면 항상 0건 | 후속 | 버그·장애 | 이 변경 | 아니오 | 공고가 있는데 없다고 나옴 | 높음 | 상시채용 + 마감 임박순 | QA(3) |
| P22 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/PostingConditionClauses.kt:67 | QA | label:missing-input-validation | 공고 번호 조건이 65,536개를 넘으면 검색이 실패 | 후속 | 버그·장애 | 이 변경 | 아니오 | 그 회원의 목록이 계속 실패 | 중간 | 65,537개로 검색. 운영 공고 수는 확인하지 않음 | QA(4) |
| P23 | hirelog-web/src/hooks/useJobSearch.ts:87 | QA | label:failure-or-absence-reported-as-value | 다음 쪽 읽기가 늦거나 실패하면 무한 스크롤이 멈추고 안내가 없음 | 후속 | 성능·손해 | 기존 | 아니오 | 목록이 끝난 것처럼 보임 | 중간 | 다음 쪽 요청을 실패시킴 | QA(6) |
| P24 | hirelog-api/src/main/kotlin/com/hirelog/api/common/exception/GlobalExceptionHandler.kt:20 | QA | label:missing-input-validation | 읽을 수 없는 본문이 400 이 아니라 500 | 후속 | 버그·장애 | 기존 | 아니오 | 서버 장애로 집계됨 | 높음 | 내 기준에 baseSalary=-1 | QA(7) |
| P25 | hirelog-api/src/test/kotlin/com/hirelog/api/relation/application/memberjobsummary/JobRatingDbTest.kt:1 | QA | label:doc-claim-contradicts-code | 설계 6절의 «겹친 요청» 시험이 없음 | 후속 | 성능·손해 | 이 변경 | 아니오 | P4 를 놓침 | 높음 | 시험 폴더에 동시 실행 시험 0건 | QA(8) |
| P26 | hirelog-api/src/main/kotlin/com/hirelog/api/relation/domain/type/RatingReason.kt:16 | 정합성 | label:doc-claim-contradicts-code | 항목 네 개의 이유가 2개씩(설계는 3~4개로 시작) | 사소 | 동작 무관 | 이 변경 | 아니오 | 고를 이유가 좋음과 싫음뿐 | 높음 | — | 정합성(R-15) |
| P27 | hirelog-web/src/utils/jobCard.ts:103 | 정합성 | label:doc-claim-contradicts-code | 겹친 기술 0개, 1배일 때 근거를 안 그림 | 사소 | 동작 무관 | 이 변경 | 아니오 | «안 맞음»과 «모름»이 구분되지 않음 | 중간 | — | 정합성(R-17) |
| P28 | hirelog-web/src/components/jobs/JobCardSections.tsx:26 | 정합성 | label:doc-claim-contradicts-code | 공고 소개의 첫 문장이 아니라 첫 줄을 씀 | 사소 | 동작 무관 | 이 변경 | 아니오 | 한 문단이면 잘린 채 보임 | 높음 | — | 정합성(R-18) |
| P29 | hirelog-web/src/hooks/useBookmark.ts:57 | QA | label:duplicated-logic-diverges | 지원 공고를 저장 해제한 뒤 제외하면 화면만 저장으로 보임 | 사소 | 동작 무관 | 이 변경 | 아니오 | 새로고침 전까지 저장 표시가 틀림 | 높음 | — | QA(9) |
| P30 | hirelog-web/src/utils/jobSearchFilter.ts:101 | QA | label:missing-input-validation | 주소의 모르는 도메인과 아주 큰 연차를 그대로 보내 400 | 사소 | 동작 무관 | 이 변경 | 아니오 | 손으로 고친 주소에서 목록이 안 열림 | 높음 | — | QA(10) |
| P31 | hirelog-api/src/main/resources/db/migration/V35__fill_job_summary_posting_conditions.sql:13 | QA | label:duplicated-logic-diverges | 소수, 문자열 연차 같은 이상한 원본에서 매퍼와 값이 다름 | 사소 | 동작 무관 | 이 변경 | 아니오 | 실제 원본에 있는지는 확인하지 않음 | 높음 | — | QA(11) |
| P32 | hirelog-api/src/main/kotlin/com/hirelog/api/relation/presentation/controller/dto/JobRatingReq.kt:10 | QA | label:missing-input-validation | 평점 4.9 가 4 로 저장됨 | 사소 | 동작 무관 | 이 변경 | 아니오 | 화면은 정수만 보냄 | 높음 | — | QA(12) |

## 3. 의심(재현하지 못함)

- 관리자가 제외하기 전에 상세를 읽어 둔 후보는 제외 뒤에도 저장될 수 있음(QA 14)
- 회사 원본이 수집 완료가 아닌 상태에서 저장을 해제하면 단계가 남음. 운영에서 그렇게 되는 경로는 못 찾음(QA 15)

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226166653332343536313137333065316365222c226133663564666166383164343131653131222c226131376631303036363463643832663235225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061666533323435363131373330653163653a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061336635646661663831643431316531313a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061313766313030363634636438326632353a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d726174696e672d636172642d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2233386337343130636464373963363634323362646261336365653962363566363538613136626165227d7d7d -->
