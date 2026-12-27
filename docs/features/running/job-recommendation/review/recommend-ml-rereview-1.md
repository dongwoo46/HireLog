# 재리뷰 2회차: 추천 묶음 1 (4841f92..90a537e)

- 리뷰어 실행: ab245a6841fb9368b
- 검토 커밋: 90a537e (4841f92 대비)
- 앞 회차: docs/features/running/job-recommendation/review/recommend-ml-panel.md
- 정정: 초안은 P12, P17, P22 를 «사람이 정함» 으로 적었으나 구현한 AI 의 판단이라 고침. 사람이 정한 것은 P11 의 파일 보관뿐

## 1. 요약

- 머지 판정: 가능. 🔴 0건. 새 발견 🟡 2건, 🟢 3건
- 조건: 데스크탑 전체 시험 통과. 코드만 읽었고 시험은 돌리지 않음
- 뮤테이션: 확인 불가(증분 실행 기록 없음)
- test-health 0건 · 사양 안 꼴만 봄 · 파이썬 Q3·Q4·S1·S5 못 잼
- 형식 검사: 못 함(요청에 review-lint 줄 없음)

## 2. 지난 지적

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P1 | 고침 | RecommendFeatureWriteService.kt:13 트랜잭션, RecommendFeatureCommitDbTest |
| P2 | 고침 | scheduler.py:89-94 가 실행을 닫고 VECTOR_CRASHED 를 올림 |
| P3 | 고침 | RecommendFeatureScheduler.kt:30, PipelineRunJpaRepository.kt:37 |
| P4 | 고침 | RecommendFeatureService.kt:108-116 |
| P5 | 고침 | vector_runner.py:112-124 |
| P6 | 고침 | CareerProfileParser.kt:27-39 |
| P7 | 고침 | CareerProfile.kt:84-87, profile_file.py 의 _CLASSIFIER_RANGES |
| P8 | 고침 | postgresql.conf:50. infra 배포는 따로 |
| P9 | 고침 | CareerProfileController.kt:39-40 |
| P10 | 고침 | careerProfile.ts:37-40 |
| P11 | 고침 | RecommendFeatureJdbcStore.kt:26-30. 파일 보관은 사람이 정함 |
| P12 | 수용 | 배포 전에 확인할 일로 남김(구현한 AI 의 판단) |
| P13 | 고침 | RecommendFeatureService.kt:91 |
| P14 | 고침 | CompanyFeatureReader.kt:75-83 |
| P15 | 고침 | RecommendFeatureService.kt:125-126 |
| P16 | 고침 | careerProfile.ts:69 |
| P17 | 수용 | 운영 공고 790건을 재서 그대로 둠(구현한 AI 의 판단) |
| P18 | 고침 | vector_runner.py:99-109 |
| P19 | 고침 | embedding_model.py:14, CareerProfile.kt:34 |
| P20 | 고침 | test_main_schedulers.py:44, main-kafka-crash.root-cause.md |
| P21 | 고침 | main_kafka.py 의 함수 나눔 |
| P22 | 수용 | 기존 28개 파일과 같은 색이라 그대로 둠(구현한 AI 의 판단) |
| P23 | 고침 | CareerProfileParser.kt:45 |
| P24 | 고침 | CareerProfile.kt:58 |
| P25 | 고침 | vector_runner.py 의 MEMORY_LOW 메시지 |

## 3. 새 발견

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence |
|---|---|---|---|---|---|---|---|---|---|---|
| N1 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureScheduler.kt:32 | 정확성 | AE21 | 회원이 모두 실패해도 실행이 SUCCEEDED, changed=0 으로 남음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 회원별 실패를 null 로 바꾸면서 전부 실패한 경우를 나누지 않음. 장애는 올라감 | 높음 |
| N2 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureService.kt:116 | 보안 | SC23 | 저장 실패 예외를 통째로 기록해 salaryDiff 가 API 로그와 Loki 로 나갈 수 있음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | pgjdbc 배치 예외 메시지에 바인딩 값이 실림(logServerErrorDetail 기본 true) | 중간 |
| N3 | preprocess-pipeline/src/recommend/vector_runner.py:66 | 정확성 | label:failure-or-absence-reported-as-value | 계산할 공고가 없는 회차는 VECTOR_CRASHED 를 닫지 않음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 판정이 finish_run 에만 있음 | 높음 |
| N4 | preprocess-pipeline/src/recommend/vector_runner.py:121 | 표준 | FH6 | 실패 로그에 공고 번호가 없음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 번호는 finish_run 까지 가야 저장됨 | 높음 |
| N5 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/presentation/controller/CareerProfileController.kt:39 | 정확성 | label:failure-or-absence-reported-as-value | 올리다 끊긴 요청이 400 경고가 아니라 500 오류 로그가 됨 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 본문을 직접 읽어 IOException 처리기로 감 | 중간 |

## 4. 새 발견의 처리

모두 이 PR 에서 고침. 새 시험은 고치기 전에 실패하는 것을 확인함. 고친 뒤의 독립 재리뷰는 하지 않음

| ID | 고친 방법 |
|---|---|
| N1 | 회원이 있는데 모두 실패하면 실행을 FAILED 로 남김 |
| N2 | 예외 객체 대신 종류와 발생 자리만 로그에 남김(회원별 실패, 회차 실패 두 곳) |
| N3 | 계산할 공고가 없는 회차도 VECTOR_CRASHED 를 닫음 |
| N4 | 실패 로그에 공고 번호를 넣음 |
| N5 | 끊긴 업로드를 400 으로 답함 |

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226162323435613638343166623933363862225d2c226b6565704f70656e223a747275652c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061623234356136383431666239333638623a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061623234356136383431666239333638623a20eb8c80ec8381ec9d8420ebaaa8eba5b4eb8a9420eca780eb829c20c2abed9995ec9db820ebaabb20ed95a8c2bb20ed9689ec9d8020ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20ebaaa9eba19dec9db420ec9e88eb8a9420ed9a8cecb0a8eba78c20eb8babec8ab5eb8b88eb8ba420e2809420ec9db420ed9a8cecb0a8eba19ceb8a9420eb8babeca78020ec958aec9598ec8ab5eb8b88eb8ba4225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d6d6c2d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2239363330316539393934393734366635333066633765316437353065663862613465636235613139227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2262393732366339623333663530393166633835313836343762333138396135396466383763626437227d7d7d -->
