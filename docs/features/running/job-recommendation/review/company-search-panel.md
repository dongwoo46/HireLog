# 코드 리뷰 1회차: 회사 조건 검색의 회사 값 10분 보관

## 0. 메타데이터

| 항목 | 값 |
|---|---|
| 리뷰 대상 | `origin/develop...5df6c01` (884242e 와의 비교) 소스 2, 시험 2, 문서 2 |
| 기준 | `rule-pointer --list` 결과: architecture, common, tests, workflow. 요청에 따라 data-access 의 캐싱 조항(DA25~DA38)도 참고로 대조 |
| 프로필 | consumer |
| 리뷰어 | Claude Opus 5.6 (구현자와 독립된 맥락) |
| 날짜 | 2026-12-27 |

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 회사 조건 검색이 요청마다 회사 전체 원본을 읽고 해석하는 비용을 서버 메모리 10분 보관으로 없앰 |
| 사람 요약 | 직원 수, 매출, 연봉, 도메인 조건 검색을 회사 수와 무관하게 빠르게 함 <br> 새 `CompanyBriefCatalog`, 이를 쓰는 `PostingIdResolver`, 시험 2개, 기능 문서 2개 |
| 리뷰한 렌즈 | 의도 · 필요성 · 설계 · 근본성 · 표준 · 정확성(읽기만) · 회귀 시험 |
| 수정 지킴 확인 | 수정 지킴 확인 — 건너뜀 (skipped) · 도구가 Kotlin 시험을 실행 가능한 시험으로 세지 못함 · 통과 아님 |
| 뮤테이션 | 못 잼 · `mutation-run --last` 종료 4, 기록 없음 · 확인 불가(뮤테이션) |
| test-health | 확인 불가(test-health) · 종료 3, Kotlin 시험 블록 0개로 읽음 |
| 발견 | 7개 (🔴 0 · 후속 후보 7) |
| 머지 판정 | 가능 — 🔴 무조건 고침 0건 · 🟡 고치길 권함 5건 · 🟢 안 고쳐도 됨 2건 |
| 위험(LLM) | low — 읽기 경로 하나만 바뀌고 쓰기, 권한, 스키마, API 계약은 그대로임 |
| 한 줄 | 보관 로직의 정상 경로에서 틀린 동작은 찾지 못함. 코드 주석의 실측값이 문서와 다르고, 읽기 실패가 이어질 때 요청이 줄을 섬 |

## 1-1. 프로필별 검토 절

### 0. 공통

- **의도** — 명확. 커밋 `의도:` 와 diff 가 맞고, 적히지 않은 동작 변경은 없음
- **필요성** — 해당 없음. 덜 필요한 변경 덩어리가 없음
- **설계** — 레포에 기존 캐시 도구(Caffeine, `@Cacheable`)가 없어 재발명 아님. 근본 원인 사슬이 선언한 층(계산값을 보관하는 자리가 없음)에서 고침. 사슬 검사기 종료 0. 형제 표의 빠짐은 C-06

### consumer 프로필

- **1. 규칙 준수** — 대조한 조항 출처: rule-pointer --list. 대조한 조항: AR0, AR3, AE21, AE18, CS14, CS1, CS5, CS17, CS18, CS25, CS28, C12, CS29, CS32, CS34, TT7, TT44, TT16, TT17, TT20, TT21, TT57. 걸린 것: CS29(C-01, C-03), TT16(C-04), TT44(C-05). 참고로 본 DA25, DA28, DA31, DA33, DA37 은 맞고, DA34 는 원격 캐시가 없어 해당 없음. DA29(C-02), DA38(C-07)은 막지 않는 지적
- **2. 사이드 이펙트** — `PostingIdResolver` 생성자의 호출처는 스프링 주입과 `PostingIdResolverTest` 뿐이고 둘 다 맞춤. `@Autowired` 를 단 보조 생성자가 하나라 스프링의 생성자 선택이 갈리지 않음. 카드, 상세, 비교, 추천은 `CompanyBriefCatalog` 를 쓰지 않아 그대로임. 메모리에는 원본이 아니라 해석한 값(소개 200자 이내)만 남음
- **3. 버그·장애 위험** — 만료 비교(`nanoTime` 뺄셈), 이중 확인, `@Volatile` 공개, 빈 결과와 실패의 미보관은 맞음. 검색 경로에 `@Transactional` 이 없어 트랜잭션 안에서 잠금을 기다리지 않음. 실패가 이어질 때의 줄 서기는 C-02

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence | 구조 고침 | 재현 | 기대 | 실제 | 고칠 자리 | 놓친 장치 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| C-01 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyBriefCatalog.kt:14 | 표준 | CS29 | 주석의 실측값(1,000곳 0.45초, 3,000곳 1.1초)이 같은 날, 같은 조건(회사당 10KB)으로 적은 문서 두 곳과 커밋 본문의 값(311ms, 910ms)과 다름 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 대표값 컬럼으로 바꿀 시점을 정할 때 어느 숫자가 맞는지 알 수 없음 | 높음 | 주석에는 숫자를 빼고 문서 위치만 두거나 311ms, 910ms 로 맞춤 | — | — | — | — | CS29 |
| C-02 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyBriefCatalog.kt:40 | 정확성 | DA29 | 읽기가 실패하면 잠금에서 기다리던 요청이 실패를 나누지 않고 한 명씩 다시 읽음. 기다리는 시간에 상한이 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | DB 연결을 못 얻는 동안(연결 대기 30초) N번째 요청은 최대 30초 × N 을 기다리며 서버 스레드를 잡음. 전에는 각자 30초 뒤 실패함. DB 가 완전히 끊기면 로그인 회원은 앞선 관심 단계 조회에서 먼저 실패하므로, 주로 로그인 없는 MCP 요청과 그 조회 뒤에 끊긴 요청이 걸림 | 중간 | 기다린 요청은 앞 읽기의 실패를 함께 받거나, `tryLock(시간)` 으로 상한을 둠. 만료된 값을 내주는 방식은 «틀린 목록 대신 오류» 설계와 부딪혀 사람 결정이 필요함 | — | — | — | — | DA29 |
| C-03 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/PostingIdResolver.kt:75 | 표준 | CS29 | «카드에 보이는 값과 같음» 주석이 이제 최대 10분 동안 틀릴 수 있음. 카드는 매번 읽고 검색은 보관한 값을 씀 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 새 회사의 공고가 카드 도메인과 다른 도메인 검색에 나올 때, 주석을 믿은 사람이 보관 지연이 아닌 다른 버그를 찾게 됨 | 중간 | — | — | — | — | — | CS29 |
| C-04 | hirelog-api/src/test/kotlin/com/hirelog/api/company/application/CompanyBriefCatalogTest.kt:94 | 회귀 시험 | TT16 | 첫 스레드가 읽기를 시작하자마자 풀어 줌. 나머지 셋이 잠금에 닿았는지 기다리지 않아, 늦게 온 스레드는 이미 보관된 값을 읽고 끝남 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 잠금을 지워도 스레드 시작이 늦은 기계에서는 초록일 수 있어 중복 읽기 방지를 확실히 지키지 못함 | 중간 | 네 스레드가 모두 `read()` 직전에 모인 뒤 출발하고, 나머지 셋이 대기 상태가 된 것을 확인한 다음 풀어 줌 | — | — | — | — | TT16 |
| C-05 | hirelog-api/src/test/kotlin/com/hirelog/api/company/application/CompanyBriefCatalogTest.kt:45 | 표준 | TT44 | 내부 협력자 `CompanyBriefReader` 의 호출 횟수를 단언함. 포트 `findAll` 의 횟수 단언은 보관 계약이라 문제없음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 회사 값 해석을 묶거나 나누는 리팩터만 해도 동작이 같은데 시험이 깨짐 | 중간 | 이 줄을 빼거나, 원본을 바꾼 뒤에도 10분 안에는 옛 값이 나오는지로 단언함 | — | — | — | — | TT44 |
| C-06 | docs/features/running/job-recommendation/company-search.root-cause.md:29 | 근본성 | label:doc-claim-contradicts-code | 적힌 검색 명령은 `findAllNames` 4곳(JobSummaryAdminService:116·250, PreLlmProcessor:115, CompanyReadService:51)도 찾는데 표에 없음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 명령을 다시 돌린 사람이 빠뜨린 것인지 뺀 것인지 알 수 없음. 이름만 읽는 다른 조회라 같은 원인은 아님 | 높음 | 검색식을 `findAll()` 로 좁히거나 한 줄로 뺀 까닭을 적음 | — | — | — | — | none |
| C-07 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyBriefCatalog.kt:47 | 유지보수성 | DA38 | 다시 읽은 시간과 회사 수를 남기지 않음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 문서가 정한 전환 시점(회사 3,000곳)이 와도 운영에서 알 수 없음 | 중간 | 다시 읽을 때 건수와 걸린 시간을 로그 한 줄로 남김 | — | — | — | — | DA38 |

## 3. 범위 밖 (안 본 것)

- 시험은 실행하지 않음. «데스크탑 1063개 통과, devkit lint 통과»는 요청에 적힌 증거이고 로그는 보지 못함
- 잠금 경합과 실패가 이어지는 상황은 재현하지 않음(QA 몫). C-02 와 C-04 는 코드를 읽어 판단함
- 만료 직후 첫 요청과 그때 함께 온 요청은 문서의 측정값으로 1,000곳 0.3초, 3,000곳 0.9초쯤 기다림. 전에는 매 요청이 그만큼 걸렸으므로 지적하지 않음
- 요청 하나가 DB 연결을 둘 이상 잡는지(open-in-view 기본값과 연결 풀 10개)는 이 변경 전부터의 구조라 확인하지 않음
- `docs/findings/shards` 는 요청에 따라 보지 않음
- `review-standard-list` 는 기준 브랜치를 정하지 못해 목록을 내지 못함. 위 기준은 `rule-pointer --list` 결과를 직접 씀
