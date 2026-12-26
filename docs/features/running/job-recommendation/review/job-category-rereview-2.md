# 합동 리뷰 3회차(재확인): 마감 필터, 직무 고치기, 주 1회 재확인

- 리뷰어 실행: a13e03b377bf99852
- 검토 커밋: 9134964 (고친 변경분 e30121e..9134964)
- 새 지적 2건(🔴 1, 🟠 1). 지난 지적 4건은 모두 고침
- 시험은 돌리지 않음. 작성자 증거(연관 API 시험 17개 통과)와 코드 읽기로 판정

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 2회차에 남은 지적(R1, N2, Q6 의 409 응답, Q8)의 수정 |
| 사람 요약 | 실패 처리 중 예외 막기, 동시 수정 충돌 409 응답, 검색 색인 준비 실패를 장애로 기록 <br> 재확인 반영 스케줄러, 전역 예외 처리, 서버 시작 단계의 색인 초기화, 관리자 장애 화면 |
| 발견 | 2개 (🔴 1, 🟠 1) |
| 위험(LLM) | medium. 서버 시작 단계에 예외를 막지 않은 DB 쓰기가 새로 들어감 |

읽기 범위 밖에서 연 파일과 이유
- IncidentWriteService.kt, IncidentJpaAdapter.kt, SystemIncidentJpaRepository.kt, SystemIncident.kt, V17: 시작 단계의 장애 기록이 예외를 던지는지 확인
- JobSummaryPostingFieldsBackfill.kt, JobSummaryIndexManager.kt: 색인 준비 실패가 예외로 나오는지 확인
- GlobalExceptionHandler.kt: 예외 처리기 순서와 적용 범위 확인
- PostingRecheckApplyService.kt: closeAndPostpone 이 던질 수 있는 예외 확인
- application-local.yml 등 프로필 설정: 시작할 때 DB 의존 확인

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence |
|---|---|---|---|---|---|---|---|---|---|
| R2 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryIndexInitializer.kt:37 | 정확성 | label:required-state-not-designed | 장애 기록이 실패하면 서버가 시작되지 않음. report() 의 DB 쓰기(:52, :55)를 감싸지 않아 예외가 start() 밖으로 나감. 수정 전에는 모든 단계의 예외를 잡아 시작이 멈추지 않았음. 운영은 앞서 Flyway 와 JPA 가 DB 에 붙은 뒤라 그 사이 DB 가 끊길 때만 해당. local 프로필은 Flyway 가 꺼져 있어 V17 의 부분 고유 색인이 없으면 OpenSearch 만 꺼져 있어도 raise 의 ON CONFLICT 가 실패함. 고치기: report() 의 예외를 잡아 로그만 남기고 시험 추가 | 🔴 | 버그·장애 | 이번 수정 | 예 | 높음 |
| R3 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryIndexInitializer.kt:35 | 정확성 | label:failure-or-absence-reported-as-value | 일부 문서를 채우지 못해도 성공으로 보고 열린 장애를 닫음. JobSummaryPostingFieldsBackfill 의 update() 는 bulk 항목 오류를 로그로만 남기고 예외를 던지지 않아 실패 단계에 들어가지 않음. 고치기: 실패한 문서가 있으면 훑기를 마친 뒤 예외를 던짐 | 🟠 | 성능·손해 | 이번 수정 | 아니오 | 높음 |

## 2-1. 재리뷰: 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| R1 | 고침 | PostingRecheckApplyScheduler.kt:57 이 postponeSafely 를 부르고 :65 가 DB·트랜잭션 예외를 잡음. 시험 PostingRecheckApplySchedulerTest.kt:39. 앞줄 :52 의 장애 기록은 감싸지 않아 DB 가 끊기면 그 회차는 멈추지만 요청이 남아 10분 뒤 다시 시도됨 |
| N2 | 고침 | job-category.md:73 에 V28 을 적음 |
| Q6 | 고침 | ConcurrentEditExceptionHandler.kt:16 이 가장 높은 순서라 순서 표시가 없는 GlobalExceptionHandler.kt:19 의 Exception 처리(:223)보다 먼저 걸림. 대상 제한이 없어 모든 API 에 적용되고 낙관적 잠금 예외와 그 하위 예외만 잡음. 웹에 409 로 갈라지는 코드는 없음. 시험 ConcurrentEditExceptionHandlerTest.kt:22 |
| Q8 | 고침 | 채우기가 예외로 멈추면 JobSummaryIndexInitializer.kt:55 가 장애로 남기고 다음 시작에 성공하면 :52 가 닫음. 시험 JobSummaryPostingFieldsIndexTest.kt:134. 문서 일부만 실패한 경우는 R3 |

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226131336530336233373762663939383532225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d63617465676f72792d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2265333031323165656134663663363863336366643931396634313730643938386363663736396362227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2265333031323165656134663663363863336366643931396634313730643938386363663736396362227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2239313334393634663131393339386639376631363739386336333666653238646632343262323465227d7d7d -->
