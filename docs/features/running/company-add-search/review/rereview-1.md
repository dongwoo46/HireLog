# 코드 리뷰 결과 — company-add-search (재리뷰 · 2회차 · 범위: 1139e60..d9ab8d7)
- 리뷰어 실행: a6d9c020eff9707a2

## 0. 메타데이터

| 항목 | 값 |
|---|---|
| 리뷰 대상 | `git diff 1139e60..d9ab8d7` · head d9ab8d7 · 커밋 5개 · 54파일 (`ZzProbe*.kt` 제외) |
| 기준 | `rule-pointer --list` 가 낸 devkit 조항과 레포 `rules/` 조항 |
| 프로필 | consumer |
| 리뷰어 | Claude Opus 5.6 (구현자와 별도 실행) |
| 날짜 | 2026-12-31 |

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 한 출처만 있어도 회사를 등록하게 하고, 1회차와 QA 지적을 고친다 |
| 사람 요약 | 1. 원티드 주소 없이도 회사를 추가하고, 잘못 고른 사업장의 값이 공개되지 않게 막는다 <br> 2. 회사 추가 API, 회사 색인과 상세, 국민연금·금융위·벤처 대조, 공고 정렬, 지금 회사와 관심 회사 고르기를 건드린다 |
| 리뷰한 렌즈 | 의도 · 필요성 · 설계 · 표준 · 정확성(읽기만) · 회귀 시험 · 보안 |
| 수정 지킴 확인 | 확인 불가(API 시험이 docker 를 쓰고 샌드박스에서 네트워크가 막힘 · 통과 아님) |
| 뮤테이션 | 못 잼 — 증분 실행 기록 없음 |
| 발견 | 6개 (🔴 2 · 🟡 3 · 🟢 1) |
| 머지 판정 | 불가 예상 (C-11, C-12 · 확정은 `review-verdict`) |
| 위험(LLM) | high — 누구나 고른 사업장이 모두의 화면에 남는데, 거절한 뒤의 정리가 일부만 된다 |
| 한 줄 | 1회차 막음 C-01, C-02 는 고쳐짐. 거절한 사업장이 검색·중복 확인·벤처 값에 남는 두 곳이 새로 막음 |

## 1-1. 프로필별 검토 절

### 0. 공통

- 의도: 명확. 커밋 5개의 의도 줄과 변경이 맞음. e884718 의 «그 값으로 모은 출처까지 거둠» 만 벤처가 빠져 다름 → C-12
- 필요성: 해당 없음 — 의도와 무관한 덩어리를 못 찾음
- 설계: 원티드 상태 계산을 `wantedStatusOf` 하나로 모으고, 정렬 기본값을 `defaultSort` 하나로 모음

### consumer 프로필

- 1. 규칙 준수: TT1 → C-15 · CS29 → C-16. DA1, AR0~AR7, 레포 포트 이름은 새 위반을 못 찾음
- 2. 사이드 이펙트: `COLLECTED` 가 넓어져 회사 목록, 업종, 공고 거르기에 국민연금 등록분이 들어감(사용자 결정). `CompanyRecord` 의 새 칸은 호출한 곳이 모두 맞춰짐
- 3. 버그·장애 위험: C-11, C-12

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence |
|---|---|---|---|---|---|---|---|---|---|---|
| C-11 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyAddJdbcAdapter.kt:43 | 정확성 | label:precondition-check-missing | 수집기가 원티드 값과 안 맞아 버린 사업장도 CHOSEN 행은 그대로 남는다. 사업장만으로 추가할 때의 중복 확인이 그 행을 보고 다른 회사 번호를 돌려주고, `CompanyPensionReader.kt:50` 은 그 이름을 검색 별칭으로 넣는다. 고칠 방향: 근거가 없다고 판정한 CHOSEN 행을 거두거나 거절 표시를 남겨 두 곳에서 뺀다 | 🔴 | 버그·장애 | 이번 수정 | 아니오 | 누가 «가나» 주소에 «다라» 사업장을 잘못 고르면, 뒤에 «다라» 를 사업장으로 추가한 사람은 «가나» 로 이동하고 «다라» 는 등록되지 않는다. «다라» 검색에도 «가나» 가 나오고 고칠 화면이 없다 | 높음 |
| C-12 | preprocess-pipeline/src/crawl/nps_lookup.py:27 | 정확성 | label:new-component-not-registered | 고른 사업장의 값을 거둘 때 벤처를 빼놓는다. 벤처는 고른 사업장의 주소와 국민연금 사업장 이름으로 찾는데 `_BUILT_ON_NPS` 에 없다. 대표자까지 맞아 저장된 값은 `venture_lookup.py` 의 `_is_other_company` 도 거르지 않아 계속 남는다. 고칠 방향: 함께 거둘 출처에 `SOURCE_VENTURE` 를 넣고 시험 기대도 바꾼다 | 🔴 | 버그·장애 | 이번 수정 | 아니오 | 원티드 수집이 한 회차 이상 늦은 사이 잘못 고른 회사의 벤처 확인서가 저장되면, 국민연금·금융위·DART 를 거둔 뒤에도 모두에게 보인다 | 중간 |
| C-13 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyDetailReader.kt:12 | 정확성 | label:failure-or-absence-reported-as-value | 주소만으로 추가하면 시도 0회인 WANTED PENDING 행이 생기는데 `wantedStatusOf` 는 PENDING 을 모두 실패로 읽는다. 고칠 방향: 오류 문구나 시도 횟수가 없는 PENDING 은 «수집 중» 으로 읽는다 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 주소만으로 추가한 회사에 사업장이 더해지거나 그 회사를 지금 회사로 등록하면, 아직 읽지도 않았는데 «원티드를 읽지 못했어요» 가 다음 수집까지 보인다 | 높음 |
| C-14 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyAddJdbcAdapter.kt:57 | 정확성 | label:precondition-check-missing | 중복 확인이 사업장만 고른 경우에만 돈다. 같은 사업장이 이미 국민연금 회사로 있어도 원티드 주소와 함께 추가하면 회사가 하나 더 생긴다. 고칠 방향: 이미 있는 국민연금 회사를 원티드 회사로 잇거나 목록에서 하나만 보인다 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 사업장만으로 먼저 추가하고 나중에 주소와 함께 추가하면 같은 회사가 목록에 두 번 나온다 | 높음 |
| C-15 | preprocess-pipeline/src/crawl/company_repository.py:51 | 표준 | TT1 | «주소만으로 추가한 회사» 를 고르는 조건을 더했는데 수집기 시험이 없다. API 시험은 등록까지만 본다. 고칠 방향: `test_company_repository_db.py` 에 PENDING 행만 있는 회사가 뽑히고, 공고 회사의 실패 행은 앞서지 않는지 시험한다 | 🟡 | 동작 무관 | 이번 수정 | 아니오 | 조건이 깨지면 주소만으로 추가한 회사가 영영 수집되지 않아 화면에 안 나타나는데 시험은 통과한다 | 높음 |
| C-16 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyInfoJdbcQuery.kt:34 | 유지보수성 | CS29 | 바뀐 동작과 반대인 주석이 남음: 이 줄의 «목록과 검색에는 넣지 않음», `CompanyProfileReadService.kt:61` 의 «번호로도 열지 못함», `CompanyDetailReader.kt:72` 의 «실패했을 때만 PENDING 행을 만듦» | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 다음 사람이 국민연금 회사는 숨겨진다고 믿고 고친다 | 높음 |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| C-01 | 고침 | `CompanyProfileReadService.kt:32` 가 SUPPORTS 라 트랜잭션을 안 열고, 검색이 첫 DB 조회보다 먼저다. `open-in-view` 는 false. 시험 `searchesOutsideTransaction` |
| C-02 | 고침 | `nps_lookup.py` 의 `_match_chosen` 은 원티드 값이 있으면 주소나 인원 근거를 요구하고, 없으면 이름 대조로 돌린다. 먼저 저장한 값은 `_reread_chosen` 이 다시 대조한다. 시험 `ChosenWithWantedTest` 5개. 거절 뒤 남는 것은 C-11, C-12 |
| C-03 | 수용 | 사용자 결정: 추가 횟수 한도 없이 둠 |
| C-04 | 고침 | `jobSearchFilter.ts` 의 `defaultSort`, `withKeyword` 와 `SortBar.tsx` 의 «관련도순» 단추. 시험 2개 |
| C-05 | 고침 | `CompanyIndexScheduler.kt` 가 전용 스레드 `company-index` 를 씀. 시험 `runsOnOwnThread` |
| C-06 | 안 고침 | 안내 문구 함수만 시험이 생기고 `CompanyAddForm`, `useAddCompany` 의 요청 본문과 이동은 시험 없음. 막지 않는 행 |
| C-07 | 고침 | `CompanyProfileDbTest.kt` 의 이름 검색 시험 위에 `devkit:test-change` 근거 한 줄 |
| C-08 | 안 고침 | `CompanyAddForm.tsx:5` 의 입력칸 모양 문자열이 그대로. 막지 않는 행 |
| C-09 | 고침 | `useAddCompany.ts:26` 이 `company-profiles` 조회만 무효로 만듦 |
| C-10 | 고침 | 포트가 `CompanyProfileCommand` 로 바뀜 |

- U1: 코드 지적이 아니라 1회차 파일에 리뷰어 실행 줄이 없어 생긴 행. 리뷰어 판정은 세지 않고 `review-verdict` 가 이번 회차의 실행 기록을 대조해 닫음. 이 파일을 저장할 때 `- 리뷰어 실행: <agentId>` 줄이 필요함

정합 리뷰 지적

| 항목 | 상태 | 확인한 곳 |
|---|---|---|
| S-01 금융위·벤처가 국민연금 사업장 이름으로도 검색 | 닫힘 | `gov_repository.py` 의 `names_to_search` 를 두 출처가 씀. 시험 2개 |
| S-02 원티드 상태를 platform 과 WANTED 행으로 계산 | 닫힘 | `CompanyDetailReader.kt` 의 `wantedStatus`, `CurrentCompanyService` 도 같은 값을 씀 |
| S-03 상세에 «수집 중» 표시 | 일부 남음 | `CompanyDetailPage.tsx` 에 표시됨. 시도 전 PENDING 행이 있으면 «읽지 못했어요» 로 나옴 → C-13 |
| S-04 검색어가 있으면 관련도순 | 닫힘 | C-04 와 같음 |
| S-05 색인 별칭에 고른 사업장과 국민연금 사업장 이름 | 닫힘 | `CompanyPensionReader.kt:50` 의 `workplaceNames`. 거절한 사업장 이름까지 들어가는 것은 C-11 |

## 3. 범위 밖 (안 본 것)

- 시험을 다시 돌리지 않음. 작성자가 준 결과(API 1127개 실패 0, 웹 100개 통과, 수집기 434개 중 11개 실패이며 main 과 같음)를 그대로 받았고 로그는 못 봄
- C-11~C-14 는 코드를 읽어 판단했고 재현하지 않음
- test-health 0건 · 사양 안 꼴만 봄(웹 2, 파이썬 4파일). 파이썬 Q3·Q4·S1·S5 못 잼. 코틀린 시험은 확인 불가(test-health)
- 기준 목록 덩어리는 기준 브랜치를 정하지 못해 못 만듦. `rule-pointer --list` 로 대조함
- QA 막음 Q1~Q6 은 따로 재현하지 않음
- `progress.md` 의 «원티드 주소 필수» 와 완료 기준 첫 줄은 지금 동작과 다름(미추적 문서)
- 재리뷰 읽기 범위 덩어리를 받지 못해, 바뀐 파일과 그 호출부(`scheduler.py`, `gov_sources.py`, `company_runner.py`, OpenSearch 어댑터, 공고 정렬 코드)를 열음

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226136643963303230656666393730376132225d2c226b6565704f70656e223a747275652c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061366439633032306566663937303761323a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061366439633032306566663937303761323a20eb8c80ec8381ec9d8420ebaaa8eba5b4eb8a9420eca780eb829c20c2abed9995ec9db820ebaabb20ed95a8c2bb20ed9689ec9d8020ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20ebaaa9eba19dec9db420ec9e88eb8a9420ed9a8cecb0a8eba78c20eb8babec8ab5eb8b88eb8ba420e2809420ec9db420ed9a8cecb0a8eba19ceb8a9420eb8babeca78020ec958aec9598ec8ab5eb8b88eb8ba4225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f636f6d70616e792d6164642d7365617263682f7265766965772f636f64652d7265766965772e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2264326439613866306632666332623239343666643430666136633030666230373165653733313438227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2264396162386437616434313333356164613265386463393437316639363539626131653162633639227d7d7d -->
