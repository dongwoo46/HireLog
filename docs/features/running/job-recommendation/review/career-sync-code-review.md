# 코드 리뷰 결과 — HireLog 커리어 기록 저장 1단계 (1회차)
- 리뷰어 실행: aef91240e8f92f8af

범위: 변경분(d961830..eaed19b, 18개 파일)

## 0. 메타데이터

| 항목 | 값 |
|---|---|
| 리뷰 대상 | d961830..eaed19b, session/career-sync |
| 기준 | `rule-pointer --list` 가 낸 목록(devkit 1.14.0: architecture, backend-api, common, data-access, schema-migrations, tests + 레포 rules/) |
| 프로필 | consumer |
| 리뷰어 | code-reviewer (Claude Opus 5.6, 구현자와 독립) |
| 날짜 | 2026-12-30 |

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 맥북의 커리어 기록을 서버에 암호화해 저장하고, 전용 키로만 쓰게 하는 1단계 |
| 사람 요약 | 1 맥북 커리어 기록을 암호화해 서버에 저장하는 API 세 개를 만든다 <br> 2 새 테이블(V49), 전용 인증 체인, 암호화, 기존 커리어 파일 올리기의 본문 읽기 함수 분리 |
| 리뷰한 렌즈 | 의도 · 필요성 · 설계 · 표준 · 정확성(읽기만) · 회귀 시험 |
| 수정 지킴 확인 | 해당 없음 (기능 추가 diff) |
| 뮤테이션 | 못 잼 (실행 기록 없음 · 확인 불가) |
| 발견 | 7개 (🔴 1 · 후속 후보 6) |
| 위험(LLM) | high — 인증, 암호화, 개인 기록 삭제, 새 마이그레이션이 한 번에 들어감 |
| 한 줄 | 컨트롤러 시험이 없는 것 하나만 막음. 나머지는 권장 |

## 1-1. 프로필별 검토 절

### 0. 공통
- 의도: 명확
- 필요성: 해당 없음 (diff 가 모두 명세 8절 1단계 안)
- 설계: C-03, C-05

### consumer 프로필
- 1. 규칙 준수: C-01, C-03, C-04, C-05, C-06, C-07
- 2. 사이드 이펙트: 해당 없음. CareerProfileController 의 본문 읽기 분리는 상한, 예외, 문구가 그대로
- 3. 버그·장애 위험: C-02

## 2. 발견

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence | 구조 고침 | 재현 | 기대 | 실제 | 고칠 자리 | 놓친 장치 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| C-01 | hirelog-api/src/main/kotlin/com/hirelog/api/career/presentation/controller/CareerSyncController.kt:46 | 표준 | TT1 | 새 API 세 개를 부르는 시험이 없음. 1MB 초과 413, 깨진 본문과 잘못된 해시 400, /profile 저장이 시험으로 안 잡힘. 인증 시험은 가짜 컨트롤러를, DB 시험은 서비스를 직접 부름. 같은 꼴의 CareerProfileController 에는 시험이 있음 | 🔴 | 성능·손해 | 이 변경 | 아니오 | 상한 검사나 요청 형식이 깨져도 초록으로 머지됨. C-02 도 그래서 안 드러남 | 높음 | — | — | — | — | — | TT1 |
| C-02 | hirelog-api/src/main/kotlin/com/hirelog/api/career/presentation/controller/CareerSyncController.kt:89 | 정확성 | label:missing-input-validation | 본문이 `null` 이거나 files 에 null 이 섞이면 Jackson 이 null 을 그대로 돌려줘 NullPointerException → 400 이 아니라 500 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 잘못된 요청이 서버 오류로 기록돼 원인을 헷갈리게 함. 형제 API 는 같은 입력에 400 을 시험으로 고정 | 중간 | — | — | — | — | — | TT1 |
| C-03 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:63 | 표준 | CS1 | SHA-256 16진수 계산을 새로 짬. common/utils/Hasher.hash 가 같은 계산(UTF-8, 소문자 16진수) | 🟡 | 동작 무관 | 이 변경 | 아니오 | 같은 계산이 두 벌로 남아 따로 고쳐짐 | 높음 | — | — | — | — | — | CS1 |
| C-04 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:36 | 표준 | AE11 | 20% 초과 거절에서 warn 로그를 남기고 바로 BusinessException 을 던짐. 전역 핸들러가 또 warn 으로 남김 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 거절 한 번이 경고 두 줄이 되어 건수를 셀 때 두 배로 보임 | 높음 | 로그를 지우고 건수를 BusinessException 의 message 인자로 넘김 | — | — | — | — | AE11 |
| C-05 | hirelog-api/src/main/kotlin/com/hirelog/api/common/presentation/RequestBodyReader.kt:7 | 유지보수성 | CS5 | 공용 함수가 상한보다 1바이트 더 읽어 돌려주고 초과 판정은 호출처 세 곳이 따로 함(CareerSyncController 73, 87줄과 CareerProfileController.save) | 🟡 | 동작 무관 | 이 변경 | 아니오 | 다음 호출처가 판정을 빠뜨리면 잘린 본문이 정상으로 넘어감 | 중간 | 초과 시 던질 오류 코드를 인자로 받아 함수 안에서 거절 | — | — | — | — | CS5 |
| C-06 | hirelog-api/src/main/kotlin/com/hirelog/api/career/presentation/controller/CareerSyncController.kt:91 | 표준 | AE8 | 오류 문구에 예외 클래스 이름을 붙여 응답으로 내보냄. IllegalArgumentException 문구는 핸들러가 그대로 응답에 실음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 내부 라이브러리 이름이 응답에 드러나고 문구가 고정되지 않음 | 높음 | HttpMessageNotReadableException 으로 던지면 UnreadableBodyExceptionHandler 가 종류만 로그에 남기고 고정 문구를 줌 | — | — | — | — | AE8 |
| C-07 | hirelog-api/src/main/kotlin/com/hirelog/api/auth/infra/careersync/CareerSyncSecurityConfig.kt:30 | 표준 | AE16 | 키가 없거나 틀릴 때의 401 에 WWW-Authenticate 헤더가 없음. HttpStatusEntryPoint 는 상태만 보냄. 기존 SecurityConfig 139줄도 같은 꼴 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 규칙이 요구하는 헤더 없는 401 자리가 하나 더 늘어남 | 높음 | — | — | — | — | — | AE16 |

## 3. 범위 밖 (안 본 것)

- 시험은 실행하지 않음. 작성자가 준 BUILD SUCCESSFUL 은 확인하지 않은 주장으로 둠
- test-health: 확인 불가(코틀린 시험 블록 0개로 읽음). 뮤테이션: 확인 불가(기록 없음)
- 서버 nginx 설정은 레포에 없어 /api/career-sync/profile 의 6MB 허용 여부를 못 봄
- 규칙 문구와 다르지만 지적하지 않은 것
  - 물리 삭제: rules/data-access.md 는 «물리 삭제 금지», 승인된 명세 6절은 «목록에 없는 것은 지움». 사람이 승인한 명세를 따른 것으로 봄. 규칙에 예외 한 줄이 없어 다음 작업에서 다시 부딪힘
  - 포트 이름: rules/architecture.md 는 Command, Query 로 나누라고 하지만 recommend 에 Store 포트가 이미 넷 있음
  - enum 이름 저장(SM5), 단수 테이블 이름(CS2), Swagger 설명 없음(FA4): 레포 전체가 같은 방식
