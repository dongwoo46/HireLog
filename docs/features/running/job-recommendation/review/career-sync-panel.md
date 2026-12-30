# 합동 리뷰 1회차: 커리어 기록 저장 1단계

- 검토 커밋: eaed19b (d961830 대비)
- 리뷰어 실행: aef91240e8f92f8af · a2523ca6b30f7f4bf · ad22dda071d66d401 · a460c15515449565b

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 맥북의 커리어 기록을 암호화해 저장하고 전용 키로만 쓰게 함 |
| 사람 요약 | 커리어 기록을 암호화해 서버에 저장하는 API 세 개를 만듦<br>새 테이블, 전용 인증 체인, 암호화, 본문 읽기 함수를 건드림 |
| 위험(LLM) | high. 인증, 암호화, 개인 기록 삭제, 새 마이그레이션이 함께 들어감 |
| 발견 | 13개 (🔴 3 · 🟡 8 · 🟢 2). 겹친 것을 합치기 전 24개(코드 7, 정합성 3, QA 6, 보안 8) |
| 머지 판정 | 불가. P1, P2, P3 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| P1 | hirelog-api/src/main/kotlin/com/hirelog/api/career/presentation/controller/CareerSyncController.kt:46 | TT1 | 새 API 세 개를 부르는 시험이 없음 | 🔴 | 성능·손해 | 이 변경 | 아니오 | 상한과 요청 형식이 깨져도 초록으로 머지됨 | 코드+QA+정합성 |
| P2 | hirelog-api/src/main/kotlin/com/hirelog/api/career/presentation/controller/CareerSyncController.kt:89 | label:missing-input-validation | 본문 null, 목록 속 null 이 500 (판정 갈림: 코드 🟡 · QA 🔴) | 🔴 | 성능·손해 | 이 변경 | 아니오 | 보낸 쪽 잘못이 서버 장애로 기록됨 | 코드+QA |
| P3 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:35 | label:doc-claim-contradicts-code | 암호화 키를 바꾸면 목록 요청이 계속 거절됨 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 설계 5절의 «다시 올리면 된다» 가 안 됨 | 정합성 |
| P4 | hirelog-api/src/main/kotlin/com/hirelog/api/auth/infra/careersync/CareerSyncSecurityConfig.kt:31 | label:required-state-not-designed | 로그인 쿠키를 같이 보내면 저장 계정이 바뀜 | 🟡 | 성능·손해 | 기존 | 아니오 | 키는 한 계정에 묶여야 함 | QA+보안 |
| P5 | hirelog-api/src/main/kotlin/com/hirelog/api/career/infra/persistence/jdbc/CareerDocumentJdbcStore.kt:41 | label:concurrent-write-conflict | 동시 저장이 교착하고, 동시 목록 두 개가 20%를 넘게 지움 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 맥북 한 대면 드묾 | QA |
| P6 | hirelog-api/src/main/kotlin/com/hirelog/api/common/config/properties/CareerSyncProperties.kt:24 | label:required-state-not-designed | 설정 조합 검사가 바인딩 안에 있어 기동 실패 로그에 키 값이 실릴 수 있음. 키 길이 검사와 틀린 키 기록이 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 저장소와 배포 로그가 공개 | 보안 |
| P7 | hirelog-api/src/main/kotlin/com/hirelog/api/career/infra/crypto/AesCareerCipher.kt:33 | label:required-state-not-designed | 암호화와 해시가 같은 키, 이름과 본문의 AAD 가 같음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 저장 전에 고치는 것이 가장 쌈 | 보안 |
| P8 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:63 | CS1 | SHA-256 계산을 새로 짬 | 🟡 | 동작 무관 | 이 변경 | 아니오 | Hasher 와 두 벌 | 코드 |
| P9 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:36 | AE11 | 거절 한 번에 경고 두 줄 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 건수가 두 배로 보임 | 코드 |
| P10 | hirelog-api/src/main/kotlin/com/hirelog/api/common/presentation/RequestBodyReader.kt:7 | CS5 | 상한 초과 판정이 호출처마다 따로 있고 오류 문구에 예외 이름이 나감 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 다음 호출처가 빠뜨릴 수 있음 | 코드 |
| P11 | hirelog-api/src/main/kotlin/com/hirelog/api/auth/infra/careersync/CareerSyncSecurityConfig.kt:30 | AE16 | 401 에 WWW-Authenticate 헤더가 없음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 규칙 요구 | 코드 |
| P12 | docs/features/running/job-recommendation/career-sync.md:80 | label:required-state-not-designed | 운영에 키를 넣는 방법이 정해지지 않음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 키가 없으면 기능이 꺼진 상태 | 정합성+보안 |
| P13 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:40 | label:required-state-not-designed | 저장 파일이 4개 이하면 하나도 못 지우고, 저장량 상한이 없음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 설계 7절 문구대로이고 실제 파일은 수백 개 | QA+보안 |

## 3. 처리

P1~P11 은 같은 브랜치에서 고침(4e7ccdd). P12 는 설계 6절에 «운영에 키를 넣기 전에» 로 남김. P13 은 후속.

고친 뒤 확인: `--tests '*Career*' '*JwtFilter*' '*McpClientFilter*' '*DevkitArchitectureTest'` 통과(맥북, 데스크탑 연결 안 됨). 독립 재리뷰는 아직 안 함.

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226165663931323430653866393266386166222c226132353233636136623330663766346266222c226164323264646130373164363664343031222c226134363063313535313534343935363562225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6361726565722d73796e632d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2234653763636464626636613430646337303037633464323336626438656236333239366432353930227d7d7d -->
