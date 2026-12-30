# 코드 리뷰 결과 — company-add-search (1회차 · 범위: 변경분)

## 0. 메타데이터

| 항목 | 값 |
|---|---|
| 리뷰 대상 | `git diff origin/main...HEAD` · head 1139e60 · 커밋 4개 · 45파일 (`ZzProbe*.kt` 제외) |
| 기준 | `rule-pointer --list` 가 낸 devkit 조항과 레포 `rules/` 조항 |
| 프로필 | consumer |
| 리뷰어 | Claude Opus 5.6 (구현자와 별도 실행) |
| 날짜 | 2026-12-30 |

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 회사 추가를 목록 화면으로 모으고, 회사와 공고를 이름 일부로도 찾게 한다 |
| 사람 요약 | 1. 로그인 사용자가 회사 목록에 회사를 추가하고, 회사와 공고를 이름 일부로 찾게 한다 <br> 2. 새 쓰기 API, 회사 색인과 5분 주기 동기화, 공고 검색 질의, 수집 대상 선정, 회사 목록과 마이페이지 화면을 건드린다 |
| 리뷰한 렌즈 | 의도 · 필요성 · 설계 · 표준 · 정확성(읽기만) · 회귀 시험 · 보안 |
| 수정 지킴 확인 | 확인 불가(시험이 docker 를 쓰고 샌드박스에서 네트워크가 막힘 · 통과 아님) |
| 뮤테이션 | 못 잼 — 증분 실행 기록 없음 |
| 발견 | 10개 (🔴 2 · 🟡 5 · 🟢 3) |
| 머지 판정 | 불가 예상 (C-01, C-02 · 확정은 `review-verdict`) |
| 위험(LLM) | high — 누구나 넣는 값이 모두의 화면에 남고, 목록 조회가 DB 연결을 쥔 채 외부 호출을 한다 |
| 한 줄 | 색인 동기화와 구조 기준선은 문제를 못 찾음. 막는 것은 트랜잭션 안 외부 호출과 확인 없는 사업장 연결 |

## 1-1. 프로필별 검토 절

### 0. 공통

- 의도: 명확. `CurrentCompanyService` 의 원티드 상태가 «없음»에서 «수집 중»으로 바뀐 것은 커밋에 안 적혔지만 추가한 회사를 바로 고르는 흐름에 필요한 변경
- 필요성: 해당 없음 — 의도와 무관한 덩어리를 못 찾음
- 설계: `ChosenWorkplace` 와 원티드 주소 해석을 옮겨 재사용함. 화면 입력칸 모양은 C-08

### consumer 프로필

- 1. 규칙 준수: DA1 → C-01 · TT1 → C-06 · TT26 → C-07 · CS5 → C-08. AR0~AR7 은 새 위반을 못 찾음
- 구조 기준선: 순환 11개가 base 와 같은 수이고 순환 머리줄 변경이 없음. 안쪽 의존 목록만 바뀌어 다시 고정한 것이 타당함
- 2. 사이드 이펙트: 수집기 대상 순서 → C-03 · 국민연금 대조 경로 → C-02 · 공용 스케줄러 스레드 → C-05
- 3. 버그·장애 위험: C-01, C-02. `replaceAll` 은 색인 번호를 DB 보다 먼저 읽어 새 회사를 지우지 않고, 여러 서버가 겹쳐도 다음 회차에 같아짐

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence |
|---|---|---|---|---|---|---|---|---|---|---|
| C-01 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyProfileReadService.kt:40 | 표준 | DA1 | 클래스에 `@Transactional(readOnly = true)` 가 걸려 있어 `findPage` 가 DB 연결을 쥔 채 OpenSearch 를 부른다. 고칠 방향: 검색을 트랜잭션 밖에서 먼저 하고 DB 읽기만 짧은 트랜잭션으로 둔다 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 운영 연결은 10개라 OpenSearch 가 30초 멈추면 목록 요청 10개가 연결을 다 쥐고 다른 API 까지 멈춘다 | 높음 |
| C-02 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyAddJdbcAdapter.kt:25 | 보안 | label:missing-input-validation | 사용자가 고른 사업장이 그 원티드 회사와 같은 곳인지 확인하지 않는다. `nps_lookup.py` 는 CHOSEN 이 있으면 주소·인원 대조를 건너뛰고 그 값을 쓴다. 고칠 방향: 원티드 값이 모이면 CHOSEN 도 주소·인원으로 대조하고, 안 맞으면 원래 이름 대조로 돌린다 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 잘못 고르거나 일부러 넣은 한 번으로 다른 회사의 인원·연봉·매출이 모두에게 보이고, 다시 추가해도 `DO NOTHING` 이라 못 고친다. 없는 사업장을 넣으면 정상 대조도 막힌다 | 높음 |
| C-03 | preprocess-pipeline/src/crawl/company_repository.py:46 | 보안 | label:precondition-check-missing | 추가한 회사가 공고 회사보다 늘 먼저 수집되는데 추가 횟수 한도와 추가한 사람 기록이 없다. 고칠 방향: 회원별 하루 한도를 두고 추가한 회원 번호를 남긴다 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 수집은 한 회차 10곳이라 한 사람이 100곳을 넣으면 공고 회사 수집이 약 10회차 밀리고 누가 넣었는지 못 찾는다 | 높음 |
| C-04 | hirelog-api/src/main/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryOpenSearchQuery.kt:94 | 정확성 | label:test-only-pure-layer-not-wiring | 이름 일치 점수는 `RELEVANCE` 정렬에서만 쓰이는데 웹에는 그 정렬이 없고 기본은 추천순이다. 완료 기준 «이름 일치가 본문 일치보다 위»가 화면에서는 안 된다. 고칠 방향: 검색어가 있으면 관련도순을 기본으로 하거나 정렬 선택지에 넣는다 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 회사명으로 찾아도 본문에만 나온 공고가 위에 섞이고 시험은 통과로 남는다 | 높음 |
| C-05 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/scheduler/CompanyIndexScheduler.kt:24 | 정확성 | label:redundant-work-per-item | 스케줄러 스레드 설정이 없어 기본 1개를 모든 주기 작업이 함께 쓰는데, 이 작업이 5분마다 OpenSearch 를 여러 번 기다린다. 고칠 방향: 스케줄러 스레드를 늘리거나 이 작업에 짧은 제한 시간을 둔다 | 🟡 | 성능·손해 | 이 변경 | 아니오 | OpenSearch 응답이 멈추면 호출마다 최대 30초씩 멈춘 요약 복구와 실패 메시지 재처리도 같이 밀린다 | 중간 |
| C-06 | hirelog-web/src/components/company/CompanyAddForm.tsx:10 | 표준 | TT1 | 회사 추가 폼과 `useAddCompany` 가 시험 없이 들어왔다. 웹에 시험 실행기도 없다. 고칠 방향: 실행기를 더하고 주소 입력 → 사업장 선택 → 요청 본문을 시험한다 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 누르면 바로 모두에게 공개되는 화면이 깨져도 자동으로 못 잡는다 | 높음 |
| C-07 | hirelog-api/src/test/kotlin/com/hirelog/api/company/application/CompanyProfileDbTest.kt:511 | 표준 | TT26 | 기존 시험의 기대를 «기호도 그대로 비교»에서 «기호는 빼고 비교»로 바꾸면서 `devkit:test-change` 근거 주석이 없다. 고칠 방향: 바꾼 근거 한 줄을 단다 | 🟡 | 동작 무관 | 이 변경 | 아니오 | `%` 로 «100%회사»를 못 찾게 된 것이 정한 일인지 실수인지 다음 사람이 모른다 | 높음 |
| C-08 | hirelog-web/src/components/company/CompanyAddForm.tsx:5 | 유지보수성 | CS5 | 입력칸 모양 문자열이 `CurrentCompanyField`, `SkillField` 에 이어 세 번째로 복사됐다. 고칠 방향: 공용 상수나 입력 컴포넌트로 모은다 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 모양을 바꿀 때 세 곳 중 하나를 빠뜨리기 쉽다 | 높음 |
| C-09 | hirelog-web/src/hooks/useAddCompany.ts:26 | 유지보수성 | label:doc-claim-contradicts-code | 주석은 회사 화면의 조회만 새로 읽는다고 하는데 `invalidateQueries()` 는 앱의 모든 조회를 무효로 만든다. 고칠 방향: 회사 조회 키로 좁힌다 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 회사를 추가할 때마다 상관없는 조회까지 다시 나간다 | 높음 |
| C-10 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/port/CompanyAddPort.kt:5 | 표준 | label:rule-lives-in-prose-not-tool | 레포 `rules/architecture.md` 의 쓰기 포트 이름은 `{Entity}Command` 인데 `CompanyAddPort` 로 지었다. 고칠 방향: 규칙대로 바꾸거나 규칙에 예외를 적는다 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 쓰기 포트를 이름으로 찾을 때 빠진다 | 중간 |

## 3. 범위 밖 (안 본 것)

- 시험을 다시 돌리지 않음. 작성자 로그에서 1120개 중 `noPackageCycles` 1건 실패만 확인했고, 다시 고정한 뒤의 통과 로그는 못 봄
- 바뀐 코틀린 시험 파일은 `test-health` 가 블록 0개로 읽음: 확인 불가(test-health)
- C-01, C-02, C-05 는 코드와 설정을 읽어 판단했고 재현하지 않음
- 남긴 후속(색인 생성 동시 경합, 1만 건 뒤 쪽, 띄어쓰기 반대 방향, «(주)»만 검색)은 다시 적지 않음. «응답 지연 30초»는 C-01 때문에 목록 지연에 그치지 않음

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22eab3a0eba6ac20ec9786ec9d8c222c2266696c6573223a5b5d2c2272756e73223a5b5d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f636f6d70616e792d6164642d7365617263682f7265766965772f636f64652d7265766965772e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2264326439613866306632666332623239343666643430666136633030666230373165653733313438227d7d7d -->
