# 코드 리뷰 결과 — company-add-search (재리뷰 · 3회차 · 범위: d9ab8d7..26b31ff2)
- 리뷰어 실행: a84ae3e5503825dd9

## 0. 메타데이터

| 항목 | 값 |
|---|---|
| 리뷰 대상 | `git diff d9ab8d7..26b31ff2` · head 26b31ff2 · 커밋 1개 · 11파일 (변경분) |
| 기준 | `rule-pointer --list` 가 낸 devkit 조항과 레포 `rules/` 조항 |
| 프로필 | consumer |
| 리뷰어 | Claude Opus 5.6 (구현자와 별도 실행) |
| 날짜 | 2026-12-31 |

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 수집기가 버린 사업장의 값이 검색, 중복 확인, 벤처 정보에 섞이지 않게 한다 |
| 사람 요약 | 1. 원티드와 안 맞아 버린 사업장을 거절로 표시해 검색, 중복 확인, 벤처 값에서 뺀다 <br> 2. 국민연금 수집기의 거두기 순서, 회사 추가 저장, 회사 상세의 원티드 상태를 건드린다 |
| 리뷰한 렌즈 | 의도 · 표준 · 정확성(읽기만) · 회귀 시험 · 지난 지적 판정 |
| 수정 지킴 확인 | 잡음 (caught) — 파이썬 시험 2파일만 잼. 코틀린 시험은 확인 불가(docker 를 쓰는데 샌드박스에서 막힘 · 통과 아님) |
| 뮤테이션 | 못 잼 — 증분 실행 기록 없음 |
| 발견 | 1개 (🔴 0 · 🟡 1) |
| 머지 판정 | 불가 — 🔴 무조건 고침 0건 · 지난 지적 미해결 1건(U1) · 🟡 고치길 권함 1건 · 🟢 안 고쳐도 됨 0건 (재리뷰 · 3회차) |
| 위험(LLM) | medium — 저장한 값을 지우는 경로를 넓혔지만, 지우는 조건은 «원티드와 안 맞음» 하나이고 시험이 지킨다 |
| 한 줄 | 막음 C-11, C-12 는 고쳐짐. 코드에서 막는 지적은 없고, 실행 기록 행 U1 만 열려 있음 |

## 1-1. 프로필별 검토 절

### 0. 공통

- 의도: 명확. 커밋의 의도 줄과 변경이 맞음
- 필요성: 해당 없음 — 의도와 무관한 덩어리를 못 찾음
- 설계: 거절 표시로 새 상태를 만들지 않고 기존 `NO_MATCH` 와 `withdraw_gov_data` 를 다시 씀

### consumer 프로필

- 1. 규칙 준수: 지난 지적과 닿는 조항(CS29, TT1)만 대조함. 새 위반은 못 찾음
- 2. 사이드 이펙트: CHOSEN 행을 읽는 곳(중복 확인, 검색 별칭, 벤처 주소, 수집 대상 고르기, 지금 회사 조회)을 따라가 봄. `NO_MATCH` 로 바뀌고 값이 비면 모두 빠짐. 남는 경우는 C-17
- 3. 버그·장애 위험: 막을 것은 못 찾음

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence |
|---|---|---|---|---|---|---|---|---|---|---|
| C-17 | preprocess-pipeline/src/crawl/nps_lookup.py:48 | 정확성 | label:precondition-check-missing | 고른 사업장을 `NO_EVIDENCE` 로 버릴 때만 거절로 표시한다. `SEVERAL_MATCHED`, `NAME_NOT_FOUND`, `TOO_MANY_WORKPLACES` 로 확인하지 못해 이름 대조로 넘어간 경우에는 CHOSEN 행이 남는다. 이름 대조로 다른 사업장을 저장한 뒤 CHOSEN 을 지우기 전에 멈춰도 같다. 다음 회차는 `_refresh` 로 가서 CHOSEN 을 다시 보지 않는다. 고칠 방향: 이름 대조가 다른 사업자번호를 찾으면 이유와 무관하게 거절로 표시한다 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 잘못 고른 사업장이 하필 같은 달에 두 줄이거나 석 달 넘게 안 보이면, 그 이름 검색과 중복 확인에 이 회사가 계속 나온다. API 검색이 수집기와 같은 건수 상한을 써서 흔한 경우는 아니다 | 높음 |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| C-11 | 고침 | `nps_lookup.py:48`, `:102` 가 `NO_EVIDENCE` 때 `rejects_chosen` 을 주고, `gov_runner.py:218` 이 CHOSEN 을 `NO_MATCH` 로 바꾸며 값을 비운다. 그래서 `CompanyAddJdbcAdapter.kt:45` 의 중복 확인과 `CompanyPensionReader.kt:50` 의 별칭에서 빠지고, 색인은 5분마다 전체를 다시 넣는다. 다시 고르기는 `ON CONFLICT` 가 `NO_MATCH` 행만 바꾼다. 소스를 되돌리면 바뀐 파이썬 시험이 빨강. 다른 이유로 남는 경우는 C-17 |
| C-12 | 고침 | `nps_lookup.py:28` 의 `_BUILT_ON_NPS` 에 `SOURCE_VENTURE` 가 들어갔고, 저장 전에 버리는 길도 `:50` 에서 벤처를 거둔다. 시험 `test_대조해_근거가_없으면_저장한_값과_그_값으로_모은_출처를_거둔다` 가 기대값을 지킴 |
| C-13 | 안 고침 | 일부만 고침. 회사 상세(`CompanyDetailReader.kt:57`)는 오류 문구 없는 PENDING 을 «수집 중» 으로 읽는다. 주소만으로 추가한 회사를 지금 회사로 등록한 경우는 남음: `CurrentCompanyService.kt:56` 이 `wantedStatusOf("PENDING")` 을 그대로 써 «읽지 못함» 이 나온다. `JobPreferenceJdbcStore.kt:46` 이 상태만 읽고 오류 문구는 읽지 않음. 막지 않는 행 |
| C-16 | 고침 | 짚은 주석 세 곳(`CompanyInfoJdbcQuery.kt:34`, `CompanyProfileReadService.kt:61`, `CompanyDetailReader.kt:75`)이 지금 동작과 맞음 |
| C-06 | 안 고침 | 이번 범위에 웹 파일이 없음. 막지 않는 행 |
| C-08 | 안 고침 | `CompanyAddForm.tsx:5` 의 입력칸 모양 문자열이 그대로. 막지 않는 행 |
| C-14 | 안 고침 | `CompanyAddJdbcAdapter.kt` 의 `add` 는 주소가 있으면 중복 확인을 거치지 않음. 막지 않는 행 |
| C-15 | 안 고침 | `test_company_repository_db.py` 에 주소만으로 추가한 회사의 시험이 없음. 막지 않는 행 |

- U1: 코드 지적이 아니라 1회차 파일에 리뷰어 실행 줄이 없어 생긴 행이라 판정하지 않음. `review-verdict` 를 돌리니 이번 위임문에서 대상 목록을 읽지 못해 이 회차로는 닫지 않음. 까닭: `리뷰 대상 (…, 11개).` 뒤에 같은 줄로 문장이 이어지면 `reviewer-transcript.js` 의 `targetSection` 이 거기서 끊고 아래 목록을 버림

## 3. 범위 밖 (안 본 것)

- 전체 시험은 다시 돌리지 않고 작성자 로그를 읽음. API 1128개 중 1개 실패(`noPackageCycles`), 기준선을 다시 고정한 뒤 통과. 수집기 435개 중 11개 실패는 모두 `test_missed_postings_e2e`. main 과 건수가 같다는 말은 확인하지 못함
- 직접 돌린 것: 사본에서 파이썬 시험 2파일 51개 통과와 `guards-fix`. C-17 은 사본에서 `TOO_MANY_WORKPLACES` 하나만 값을 넣어 거절 표시가 안 붙는 것을 확인했고, 나머지 이유와 중간 멈춤은 코드로만 읽음
- 구조 기준선은 순환 11개와 바뀐 한 줄(의존 143 → 144)만 보고, main 의 기준선과는 대조하지 않음
- test-health 는 확인 불가(시험 블록 0개로 읽혀 종료 3)
- 수정 커밋이 다른 것을 깼는지는 사냥하지 않음(재리뷰 규칙). 판정하다 본 것 하나: `test_nps_lookup.py:355` 의 기대값을 바꾸면서 `devkit:test-change` 근거 줄이 없음(TT26). C-12 가 시킨 변경이고 단언이 더 넓어져 지적 행으로는 세지 않음
- 기준 목록 덩어리는 기준 브랜치를 정하지 못해 못 만듦. `rule-pointer --list` 로 대조함
- 범위 밖에서 연 파일과 이유: `CompanyPensionReader.kt`, `CompanyIndexService.kt`, `CompanyIndexScheduler.kt`(C-11 별칭), `NpsWorkplaceClient.kt`, `nps_client.py`, `gov_client.py`(C-17 이 얼마나 나는지), `venture_lookup.py`, `gov_sources.py`(C-12), `CurrentCompanyService.kt`, `JobPreferenceJdbcStore.kt`, `CurrentCompanyDbTest.kt`, `companyInfo.ts`(C-13), `company_repository.py`, `CompanyAddForm.tsx`(안 고친 행)

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226138346165336535353033383235646439225d2c226b6565704f70656e223a747275652c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061383461653365353530333832356464393a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061383461653365353530333832356464393a20eb8c80ec8381ec9d8420ebaaa8eba5b4eb8a9420eca780eb829c20c2abed9995ec9db820ebaabb20ed95a8c2bb20ed9689ec9d8020ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20ebaaa9eba19dec9db420ec9e88eb8a9420ed9a8cecb0a8eba78c20eb8babec8ab5eb8b88eb8ba420e2809420ec9db420ed9a8cecb0a8eba19ceb8a9420eb8babeca78020ec958aec9598ec8ab5eb8b88eb8ba4225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f636f6d70616e792d6164642d7365617263682f7265766965772f636f64652d7265766965772e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2264326439613866306632666332623239343666643430666136633030666230373165653733313438227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2264396162386437616434313333356164613265386463393437316639363539626131653162633639227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2232366233316666323462653931343766366264316364663330396463353937393561333837613965227d7d7d -->
