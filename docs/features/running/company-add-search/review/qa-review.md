# QA 검증 — company-add-search

대상: `/Users/dongwoo/Desktop/HireLog/.worktrees/company-add-search` 미커밋 변경. 키워드 검색(`JobSummaryOpenSearchQuery.kt`)과 수집기 대상 조회(`company_repository.py`)는 나중에 들어온 상태를 다시 받아 판정했다.
실행 장소: 맥북 로컬(데스크탑은 SSH 추가 인증 때문에 못 씀). 경로 줄임: `api/` = `hirelog-api/src/main/kotlin/com/hirelog/api/`, `pipe/` = `preprocess-pipeline/src/crawl/`.

판정: 막음 6건, 후속 6건.

## 지적 표

| ID | file:line | 렌즈 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 확신도 | 근거 조항 | 재현·기대·실제 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Q1 | `pipe/gov_repository.py:64-66`, `:138` | QA | 추가한 회사가 정부 출처 대상에 두 번 나옴 | 막음 | 높음. 추가한 회사마다 국민연금·벤처를 회차마다 두 번 읽고, 회차당 20칸(`gov_runner.py:30`)에서 다른 회사를 밀어냄 | 이번 변경이 만든 상태 | 예. 전에는 한 회사가 WANTED 와 CHOSEN 중 하나만 가짐(138줄 주석의 전제) | 추가한 회사는 원티드를 모으면 두 행이 모두 FETCHED 라 `JOIN basis = ANY(...)` 가 두 줄이 됨 | 높음 | DA26(같은 원격 조회는 한 번만) | 재현 E3. 기대 `[2, 1]` · 실제 `[2, 2, 1]`, limit 2 면 `[2, 2]` 로 다른 회사가 빠짐 |
| Q2 | `api/company/infra/persistence/opensearch/CompanyOpenSearchAdapter.kt:69-73`, `:89-93` | QA | 전체 동기화가 회사를 읽은 뒤 추가된 회사를 색인에서 지움 | 막음 | 중간. 201 을 받은 회사가 다음 동기화(5분 간격)까지 목록에서 사라짐. DB 와 상세는 남음 | 새 코드 | 새 기능 | `deleteOthers` 가 먼저 읽은 목록에 없는 문서를 모두 지움 | 높음(순서를 고정해 재현 · 실제 빈도는 안 잼) | 완료 기준 1 «목록에 바로 보이고» · DA15(여러 인스턴스가 동시에 돈다고 가정) | 재현 E2. 기대 `[9]` · 실제 `[]`, 다음 동기화 뒤 `[9]` |
| Q3 | `api/company/infra/persistence/opensearch/CompanySearchQueries.kt:33-35`, `api/job/infra/persistence/opensearch/JobSummaryOpenSearchQuery.kt:439-451` | QA | 긴 검색어에서 OpenSearch 가 질의를 거절해 예외가 남 | 막음 | 중간. 공고 문장을 붙여 넣으면 오류 화면. 처리기를 읽어 보면 500 응답 | 새 코드 | 예(옛 코드는 글자 수 제한이 없는 DB 비교와 multi_match · 옛 코드를 돌려 확인하지는 않음) | 검색어 길이 상한이 없고 prefix·wildcard 가 자동자 한도를 넘김 | 높음 | LA19(입력 크기 상한) | 재현 E2·E4. 회사: 한글 300자 정상, 400자 실패. 공고: 영문 500자 정상, 1000자 실패. 한글 1500자 정상, 3000자 실패. 기대 빈 결과나 400 |
| Q4 | `api/company/application/CompanyAddService.kt:22-23` | QA | 원티드에서 사라진(GONE) 회사는 거절하면서 CHOSEN 행은 저장함 | 막음 | 중간. 거절한 회사가 정부 출처 대상이 되고, 거절된 사람이 고른 사업장이 그 회사의 대조 기준으로 남음 | 새 코드 | 새 기능 | `port.add` 가 커밋한 뒤에 검사함 | 높음 | DA4(응답 하나로 끝나는 일은 원자적) | 재현 E2·E3. 기대 `[WANTED:GONE]` · 실제 `[CHOSEN:FETCHED, WANTED:GONE]`. GONE 과 CHOSEN 을 함께 가진 회사는 국민연금 대상에 나옴 |
| Q5 | `api/company/infra/persistence/jdbc/CompanyAddJdbcAdapter.kt:20` | QA | 이름이 빈 프로필이 있으면 고른 이름을 버려 이름 없는 회사가 목록에 뜸 | 막음 | 중간. 고른 이름으로 찾아도 안 나옴. 원티드 수집이 성공하면 풀림 | 새 코드 | 새 기능 | 수집기는 회원이 번호로 등록한 회사의 첫 수집이 실패하면 이름 `''` 로 프로필을 만듦. 추가 SQL 은 기존 이름을 무조건 유지. 수집기 SQL 은 `NULLIF` 로 막음 | 높음 | 완료 기준 1 | 재현 E2·E3. 기대 «주식회사 새회사» · 실제 상세 이름 `[]`, 고른 이름 검색 `[]` |
| Q6 | `CompanyOpenSearchAdapter.kt:43` | QA | 색인이 없으면 회사 목록이 예외로 끝남 | 막음 | 중간. 첫 배포에서 첫 동기화 전, 또는 첫 동기화 실패 뒤 5분 동안 목록이 안 열림 | 새 코드 | 예(옛 목록은 DB) | `index_not_found_exception` 처리가 없음. 공고 검색은 같은 예외를 잡아 경고만 남김 | 높음 | 같은 레포의 `JobSummaryOpenSearchQuery` 선례 | 재현 E1. 기대 빈 목록 · 실제 `OpenSearchException ... no such index` |
| Q7 | `CompanyAddService.kt:25`, `api/common/infra/opensearch/OpenSearchConfig.kt` | QA | OpenSearch 가 응답 없이 멈추면 추가 요청이 30초 걸림 | 후속 | 중간. 저장은 끝났는데 화면은 계속 대기 | 새 호출 + 기존 클라이언트 설정 | 새 기능 | 요청 경로에서 색인을 기다리고 읽기 제한이 기본값 30초 | 높음 | LA11(제한 시간을 요청 기한 안에) | 재현 E1. `OK 3 in 30053ms`. 꺼진 상태(연결 거부)면 13ms 로 정상 |
| Q8 | `CompanyOpenSearchAdapter.kt:92` | QA | 두 서버가 함께 지우면 409 로 동기화가 실패로 기록됨 | 후속 | 낮음. 거짓 오류 로그. 지울 문서가 3천 건쯤일 때 재현 | 새 코드 | 새 기능 | `deleteByQuery` 가 충돌에서 멈춤. 스케줄러 주석은 «여러 서버가 함께 돌아도 결과 같음» | 높음 | DA15 | 재현 E1. `409 Conflict ... version_conflicts:770` |
| Q9 | `CompanyOpenSearchAdapter.kt:75-78` | QA | 색인이 없을 때 동시에 추가하면 일부가 색인에 안 들어감 | 후속 | 낮음. 다음 동기화가 채움 | 새 코드 | 새 기능 | 있는지 보고 만드는 사이의 경합. 실패는 로그만 남음 | 중간(예외 종류는 확인 안 함) | DA15 | 재현 E2. 8건 모두 성공 응답, 목록에는 1건 |
| Q10 | `CompanyOpenSearchAdapter.kt:31` | QA | 1만 번째 뒤 쪽이 앞쪽 회사를 다시 보여줌 | 후속 | 낮음. 회사가 1만 곳을 넘어야 남 | 새 코드 | 예 | `from` 을 조용히 당김 | 높음 | 없음 | 재현 E2. 100개씩 볼 때 100쪽이 99쪽과 같은 9901~10000. 30개씩이면 333쪽부터 겹침 |
| Q11 | `JobSummaryOpenSearchQuery.kt:439-445` | QA | 공고의 회사명에 띄어쓰기가 있으면 붙여 쓴 검색어로 이름 일치가 안 됨 | 후속 | 낮음. 반대 방향은 됨 | 새 코드 | 아니오 | 검색어 쪽 띄어쓰기만 뺌 | 중간(시험 색인에 nori 없음 · 운영에선 형태소 일치로 찾을 수 있음) | 완료 기준 4 는 띄어쓰기를 요구하지 않음 | 재현 E4. «카카오페이» 로 «카카오 페이» 공고를 못 찾음 |
| Q12 | `CompanySearchQueries.kt:25-39` | QA | «(주)», «㈜» 검색이 0건이고 «주식회사» 는 이름으로 못 찾음 | 후속 | 낮음 | 새 코드 | 예 | 법인 표기를 빼면 이름 비교에 쓸 글자가 없음 | 높음 | 의도한 동작인지 확인 필요 | 재현 E2. «(주)카카오 페이» 가 있어도 `(주)` → `[]` |

## 확인해 문제없던 항목 (실행함)

- 같은 번호 동시 추가 24건(8스레드): 모두 같은 id, 프로필 1행, CHOSEN 1행, 이름과 사업장도 같은 요청의 값.
- PENDING 회사: CHOSEN 이 없으면 목록 0건, 추가하면 보임. GONE 이 되면 목록과 상세에서 빠짐(동기화 전에는 항목 0, 건수 1).
- 국민연금으로만 고른 «우리 회사»: 목록 0, 검색 0, 상세 null, 단건 색인 0, 업종 선택지 없음. 색인에 억지로 넣어도 항목은 0(건수만 1).
- OpenSearch 가 꺼져 있을 때 추가: 저장 성공, 13ms.
- 색인이 없을 때 추가: 색인을 만들고 목록에 1건.
- 검색어: 빈 값과 공백은 전체, `!` `!!` `*` `?` `**` `\` `_` NUL 이모지는 오류 없이 0건. `카*오` 는 기호를 빼고 «카카오» 가 아닌 «카오» 로 찾음.
- 공고 검색어 `*` `?` `\` `a*b` 는 글자 그대로 비교, 대소문자 무시와 앞뒤 공백 제거 정상.
- 쪽 끝: 범위를 넘은 쪽과 `Int.MAX_VALUE` 는 빈 목록.
- 입력: 이름 200자 통과, 201자 거절, 다른 호스트를 붙인 주소 거절, NUL 이 든 이름·주소는 `DataIntegrityViolationException`(처리기를 읽어 보면 400).
- 수집기 원티드 대상: 추가한 회사를 고르고, 모은 뒤와 GONE 뒤에는 안 고름. 이름도 유지.

## 위험(LLM) — 읽고 판단한 것, 재현 안 함

- OpenSearch 가 죽으면 회사 목록 전체가 안 열린다. 검색 호출이 `ConnectException` 을 내는 것까지 확인했다. 목록을 OpenSearch 로 옮긴 것은 사용자 결정이라 지적이 아니라 위험으로 둔다.
- 로그인한 누구나 임의의 이름과 원티드 번호를 묶을 수 있다. 서버는 사업장이 실제로 있는지, 둘이 같은 회사인지 확인하지 않고 모두에게 공개한다.
- CHOSEN 이 있으면 국민연금은 원티드를 모은 뒤에도 고른 사업장을 우선한다(`nps_lookup.py:32`). 처음 추가한 사람이 잘못 고르면 고칠 화면이 없다.

## 증거

| 실행 | 명령 | 결과 |
|---|---|---|
| E1 | `nice -n 10 sh gradlew test --tests '*.ZzProbeCompanyAddTest'` | 9개 중 7개 실패. 탐침의 준비 SQL 잘못(auto-commit 꺼짐)이지 제품 결함이 아님. 통과한 2개의 값만 사용. `qa-run1.xml` |
| E2 | 준비 SQL 을 고치고 나머지 7개 | BUILD SUCCESSFUL. `qa-run2.xml` |
| E3 | `python -m unittest tests.crawl_tests.test_zz_probe_added_company.ZzProbe.test_probe` (임시 Postgres 16) | OK. 첫 시도는 bs4 가 없어 시험 전에 멈춤 |
| E4 | `nice -n 10 sh gradlew test --tests '*.ZzProbeKeywordTest'` | BUILD SUCCESSFUL. `qa-run3.xml` |

탐침은 관측값을 찍기만 하고 단언하지 않는다. 그래서 BUILD SUCCESSFUL 은 «문제없음» 이 아니라 «끝까지 돌았음» 이다.

```
E1 PROBE|no index: list|ERR ...OpenSearchException: Request failed: [index_not_found_exception] no such index [company_profile]
E1 PROBE|dead: search|ERR java.net.ConnectException: Connection refused in 3ms
E1 PROBE|dead: add|OK 2 in 13ms
E1 PROBE|hang: add|OK 3 in 30053ms
E1 PROBE|two servers replaceAll|[ERR ...ResponseException: ... _delete_by_query ... 409 Conflict ... "version_conflicts":770
E2 PROBE|race: right after add|([9], 9)
E2 PROBE|race: list after full sync|[]
E2 PROBE|race: detail visible|true
E2 PROBE|race: list after NEXT full sync|[9]
E2 PROBE|gone add|ERR java.lang.IllegalArgumentException: 원티드에서 사라진 회사예요. ...
E2 PROBE|gone sources after refused add|[CHOSEN:FETCHED, WANTED:GONE]
E2 PROBE|nameless detail name|[]
E2 PROBE|nameless search by chosen name|[]
E2 PROBE|concurrent same number|{OK 10=24}
E2 PROBE|concurrent first index|(8, 1)
E2 PROBE|page 100 size 100|OK total=10050 n=100 first=9901 last=10000
E3 PROBE|ids added= 2 other= 1
E3 PROBE|gov targets after wanted NPS [2, 2, 1]
E3 PROBE|gov targets after wanted VENTURE [2, 2, 1]
E3 PROBE|gov NPS limit 2 [2, 2]
E3 PROBE|gone: gov NPS targets [4, 2, 2, 1]      (4 = GONE 회사)
E3 PROBE|registered-only failure profile [('40', '[]')]
E4 PROBE|company mixed 400|ERR ... input automaton is too large: 1001
E4 PROBE|job latin 1000|ERR ... Determinizing automaton with 2002 states and 4003 transitions would require more than 10000 effort.
```

## 남은 것과 증거의 한계

- 못 지운 탐침 2개(삭제 게이트가 사람 승인을 요구 · 커밋 전에 지워야 함)
  - `/Users/dongwoo/Desktop/HireLog/.worktrees/company-add-search/hirelog-api/src/test/kotlin/com/hirelog/api/company/application/ZzProbeCompanyAddTest.kt`
  - `/Users/dongwoo/Desktop/HireLog/.worktrees/company-add-search/hirelog-api/src/test/kotlin/com/hirelog/api/job/infra/persistence/opensearch/ZzProbeKeywordTest.kt`
- 작성자의 두 번째 전체 시험(`author-full-test.log`, 22:35 끝)은 1124개 중 7개 실패로 `BUILD FAILED` 다. 실패 7개는 모두 고치기 전의 내 탐침(`ZzProbeCompanyAddTest`)이고 제품 시험 실패는 0이다. 첫 로그(1114개 통과)는 덮어써져 직접 보지 못했다. 시험이 도는 사이 소스가 바뀌었을 수 있어(키워드 검색 파일 수정 22:28:26), 탐침을 지우고 최종 상태로 한 번 더 돌려야 한다.
- 화면(웹)은 실행하지 않았다. 코드만 읽었다.
- 수집기 파이썬 탐침과 임시 Postgres 컨테이너(`zz-probe-qa-pg`)는 지웠다. `archunit_store` 는 시작 때와 같다.

## 종료 검사(시험 동반) 미통과 — 부모가 정할 것

- 시험이 없는 웹 변경 4건: `hirelog-web/src/components/profile/CurrentCompanyField.tsx`, `hirelog-web/src/components/profile/CurrentCompanyStatus.tsx`, `hirelog-web/src/pages/CompanyListPage.tsx`, `hirelog-web/src/services/companyService.ts`
- 확인한 것: `hirelog-web/package.json` 에 시험 명령과 화면 시험 도구(vitest·jest·testing-library·playwright·jsdom)가 없다. `hirelog-web/tests/` 에서 찾은 시험 파일은 모두 `.test.ts` 다.
- QA 가 채우지 않은 까닭: 시작 지시가 «코드를 고치지 않는다» 이고, 면제 주석은 소스 수정이자 사람이 검토할 판단이다.
