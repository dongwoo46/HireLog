# 합동 리뷰 1회차: 마감 필터, 직무 고치기, 주 1회 재확인

- 리뷰어 실행: a930147c4422f5fa3 · a3bb1185da79097b7 · aeb067434bb8942de
- 검토 커밋: f1d85c3 (origin/develop 대비 114개 파일)
- 출처별 건수: 코드 8, 정합성 7, QA 8 = 23건. 겹친 3건(C4와 Q4, C6과 Q5, S3과 Q2)을 합쳐 20건
- 처리 칸은 검토 뒤의 수정이다. 고친 커밋은 486bb04, e30121e
- 시험: API 749개(QA 탐침 포함), 수집기 262개 통과(486bb04). e30121e 는 연관 API 시험 53개만 다시 돌림

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 공고의 마감 여부, 잘못된 직무, 바뀐 본문을 알 수 없던 것을 마감 필터, 직무 고치기, 주 1회 재확인으로 해결 |
| 사람 요약 | 공고에 마감 표시와 필터를 붙이고, 관리자가 직무를 고치고, 저장한 공고를 주 1회 다시 읽음 <br> 공고 테이블(V24~V28), 검색 색인, 수집기, 공고 목록과 상세 화면 |
| 발견 | 20개 (막음 2, 후속 13, 사소 5) |
| 위험(LLM) | medium. 본문 덮어쓰기, 마감, 색인이 수집기와 API 에 나뉘어 있고 운영 테이블을 바꿈 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 | 처리 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| S1 | preprocess-pipeline/src/crawl/scheduler.py:65 | 정확성 | label:required-state-not-designed | 새 공고와 회사가 없는 시각은 다시 확인할 공고가 있어도 회차를 건너뜀 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 486bb04 |
| C2 | hirelog-api/src/main/resources/db/migration/V27__add_recheck_columns.sql:2 | 표준 | SM14 | V25~V27 에 잠금 대기 제한이 없어 배포 때 뒤의 조회까지 밀릴 수 있음 | 막음 | 성능·손해 | 이 변경 | 아니오 | 중간 | — | 코드 | 고침 486bb04 |
| Q1 | preprocess-pipeline/src/crawl/recheck_repository.py:28 | QA | label:required-state-not-designed | 마감일이 지나면 재확인 대상에서 빠져 연장된 공고가 계속 마감으로 보임 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 고침 486bb04. 사용자 결정 «계속 확인» |
| Q2 | hirelog-api/src/main/kotlin/com/hirelog/api/job/domain/model/JobSummary.kt:324 | QA | label:doc-claim-contradicts-code | 마감일이나 경력만 바뀌어도 변경 날짜가 남아 설계 문장과 다름 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA+정합성(S3) | 고침 486bb04. 사용자 결정 «표시함», 설계 문장을 맞춤 |
| Q3 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/PostingRecheckApplyService.kt:45 | QA | label:failure-or-absence-reported-as-value | 본문 반영이 실패하면 마감도 버려져 계속 모집 중으로 보임 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 고침 486bb04 |
| Q4 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/jpa/repository/JobSnapshotJpaRepository.kt:58 | QA | label:failure-or-absence-reported-as-value | 계속 실패하는 20건이 쌓이면 뒤의 공고가 반영되지 않음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA+코드(C4) | 고침 486bb04 |
| Q5 | preprocess-pipeline/src/crawl/content_hash.py:18 | QA | label:precondition-check-missing | 마감만 돼도 변경으로 잡혀 원문이 같은 공고에 변경 날짜가 붙을 수 있음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA+코드(C6) | 고침 486bb04 |
| Q6 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/PostingRecheckApplyScheduler.kt:33 | QA | label:required-state-not-designed | 직무 고치기와 반영이 겹치면 관리자는 500을 받고, 저절로 풀릴 충돌도 장애로 남음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 중간 | — | QA | 장애로 남기지 않게 고침 486bb04. 409 응답은 전역 예외 처리기 변경이라 열림 |
| S2 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/pipeline/PositionClassifier.kt:32 | 정확성 | label:doc-claim-contradicts-code | 내비게이션 직무에 맞는 규칙이 없음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | 정합성 | 고침 486bb04 |
| S4 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/PostingRecheckApplyService.kt:68 | 정확성 | label:failure-or-absence-reported-as-value | 변경을 확인한 시각이 아니라 반영한 시각을 저장 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 486bb04 |
| S5 | preprocess-pipeline/src/crawl/run_report.py:296 | 정확성 | label:failure-or-absence-reported-as-value | 재확인이 모두 404이고 읽힌 공고가 없으면 장애가 없음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | 정합성 | 고침 486bb04. 3건 이상일 때 알림 |
| S7 | preprocess-pipeline/src/crawl/recheck_repository.py:25 | 의도 | label:doc-claim-contradicts-code | 회원이 주소로 등록한 원티드 공고는 재확인하지 않는데 문서에 없음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | 정합성 | 문서에 범위를 적음 486bb04 |
| C1 | hirelog-api/src/main/resources/db/migration/V25__add_posting_status_to_job_summary.sql:9 | 표준 | SM12 | 컬럼 추가와 값 채우기가 한 파일에 있음 | 후속 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 고침 486bb04. V28 로 분리 |
| C3 | hirelog-web/src/pages/JobSummaryDetailPage.tsx:515 | 정확성 | label:data-lost-in-migration-or-rewrite | 직무를 고치면 쓰던 준비 메모가 사라짐 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드 | 고침 486bb04 |
| C5 | preprocess-pipeline/src/crawl/run_report.py:309 | 정확성 | label:metric-measures-wrong-scope | 모르는 모집 상태 장애가 다음 회차에 저절로 닫힘 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드 | 고침 486bb04 |
| Q7 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/crawl/WantedPostingMapper.kt:123 | QA | label:failure-or-absence-reported-as-value | 다시 읽은 마감일을 해석하지 못하면 알던 마감일이 지워짐 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | QA | 고침 e30121e |
| Q8 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryIndexInitializer.kt:39 | QA | label:failure-or-absence-reported-as-value | 색인 채우기가 멈추면 로그만 남고 다음 시작까지 다시 하지 않음 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | — | QA | 열림. 다음 시작 때 채워짐 |
| S6 | docs/features/running/job-recommendation/job-category.md:35 | 의도 | label:doc-claim-contradicts-code | 재확인 뒤 마감일 사본이 원본과 달라지는데 문서에 없음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 486bb04 |
| C7 | hirelog-web/src/components/jobs/MyJobItem.tsx:10 | 유지보수성 | label:duplicated-logic-diverges | 업종 이름표가 둘이라 같은 업종이 다르게 보임 | 사소 | 동작 무관 | 기존 | 아니오 | 높음 | — | 코드 | 열림. 전부터 있던 문제 |
| C8 | hirelog-api/src/main/kotlin/com/hirelog/api/job/domain/model/JobSummary.kt:36 | 표준 | CS29 | 직무도 고칠 수 있게 됐는데 주석에 없음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 고침 486bb04 |

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226139333031343763343432326635666133222c226133626231313835646137393039376237222c226165623036373433346262383934326465225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061393330313437633434323266356661333a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061336262313138356461373930393762373a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061656230363734333462623839343264653a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d63617465676f72792d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2265333031323165656134663663363863336366643931396634313730643938386363663736396362227d7d7d -->
