# 재리뷰 5회차: 커리어 동기화 C-01, C-02 판정과 키 배포·한국 시각 변경

- 검토 커밋: 630482ab (9a265e7d 대비 · 이 브랜치 커밋 42b49700, 86415373, ec6d735f, a0b2706a · develop 병합 내용은 제외)
- 프로필: consumer
- 리뷰어 실행: a4d09f21552b8e68f

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 비밀값 검사의 회귀 2건을 고치고, 동기화 키를 만들어 API 컨테이너에만 넣고, 동기화 시각을 한국 시각으로 저장 |
| 사람 요약 | 맥북 커리어 동기화를 운영에 켤 준비(키 생성과 전달, 시각 저장) <br> 비밀값 정규식, 키 스크립트, API 배포 워크플로와 compose, 동기화 저장 SQL |
| 리뷰한 렌즈 | 지난 막는 지적 판정 · 새 파일과 바뀐 파일의 규칙 조항 대조 · 정확성(읽기) · 보안(키가 새는 길) · 사이드 이펙트(같은 compose 를 쓰는 다른 배포) |
| 수정 지킴 확인 | 확인 불가(guards-fix 안 돌림 · 통과 아님). C-01, C-02 는 재현 명령으로 판정. 시각 수정은 작성자 증거(고치기 전 새 시험 실패)만 있음 |
| 뮤테이션 | 못 잼(실행 기록 없음) |
| 발견 | 6개 (🔴 0 · 🟡 4 · 🟢 2) |
| 머지 판정 | 가능 예상 — C-01, C-02 고침, 새 🔴 와 회귀 없음. 최종은 `review-verdict` 출력으로 |
| 위험(LLM) | high — 개인 기록을 맥북 밖으로 보내는 키를 운영에 처음 넣음 |
| 한 줄 | 막을 것은 없음. 머지 전에 D-01(secret 넣는 순서)만 바꾸면 중간 실패가 API 배포를 막지 않음 |

## 1-1. 검토 절 (consumer)

### 의도, 필요성, 설계

- 의도: 명확.
- 필요성: 해당 없음. 목적과 무관한 변경 덩어리 없음.
- 설계: `require_https`, `SyncError` 를 재사용함. DB 의 한국 시각은 이 저장소가 이미 쓰는 방식(`RecommendRequestJdbcStore.kt:18`, V17, V23)과 같음. 같은 원인의 남은 자리는 D-04.

### 1. 규칙 준수

- 대조한 목록: `rule-pointer --list` 가 낸 backend-api, common, tests, async-external, security-privacy-config, infra, architecture, data-access, ci-check 와 이 저장소 `rules/`. 걸린 것은 LA11(원격 호출 타임아웃) D-05 하나.
- SC1(저장소에 비밀 없음), SC19(암호학적 난수): 지킴. `secrets` 로 만들고 시험도 실행마다 새 값을 씀.

### 2. 사이드 이펙트

| 본 것 | 결과 |
|---|---|
| 키가 새는 길 | 스크립트는 값을 표준입력으로 `gh` 에 넘기고, 출력과 오류에는 이름만 나옴. 설정 파일은 처음부터 600 으로 만듦. 암호화 키는 맥북에 안 남음. compose 는 api-blue, api-green 에만 전달하고 `.env.prod` 에는 안 씀 |
| 배포에 값이 남나 | 남음. 매 배포가 secret 을 다시 넘김 |
| 같은 compose 를 쓰는 다른 배포 | `deploy-api-monitoring.yml` 은 redis 와 모니터링만, `deploy-preprocess.yml` 은 `--no-deps preprocess` 만 올림. api 가 빈 키로 다시 만들어지지 않음 |
| `deploy-release.yml` 경유 | `secrets: inherit` 라 세 값이 전달됨. API 배포는 `hirelog-api/` 가 바뀔 때만 돌고, 이번 범위는 해당함 |
| 빈 secret | 셋 다 비면 기동하고 동기화만 거절. 동기화 키만 있고 암호화 키가 비면 기동 실패(D-01) |
| 시각 저장 | 저장과 7일 판정이 같은 DB 한국 시각을 씀. `markSynced`, `existsSilentFor` 호출처는 `CareerSyncService` 뿐이고 모두 바뀜 |

### 3. 버그, 장애 위험

- 중간 실패: D-01. 설정 파일은 세 secret 이 모두 들어간 뒤에만 생겨, 다시 실행하면 셋 다 새로 만듦.
- 다시 실행: 설정 파일이 있으면 아무것도 바꾸지 않고 멈춤.
- 정규식 속도: 20만 자가 넘는 반복 입력 5종 모두 1초 안에 끝남.

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence | 구조 고침 | 재현 | 기대 | 실제 | 고칠 자리 | 놓친 장치 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| D-01 | preprocess-pipeline/scripts/setup_career_sync_keys.py:56 | 정확성 | label:required-state-not-designed | 동기화 키를 암호화 키보다 먼저 올림. 세 번째 저장이 실패하면 키만 있고 암호화 키가 없는 상태가 남고, `AesCareerCipher` 가 그 조합에서 기동을 거절함. 오류 문구에도 다시 실행하라는 안내가 없음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 다시 실행하기 전까지 API 배포가 헬스 체크에서 실패하고 뒤의 수집기, 웹 배포도 멈춤(옛 슬롯은 계속 동작) | 높음 | 회원 번호, 암호화 키, 동기화 키 순서로 올림. 어디서 끊겨도 API 가 기동함 | PYTHONPATH=preprocess-pipeline/src:preprocess-pipeline/scripts python3 -c 'import sys,setup_career_sync_keys as s,tempfile,pathlib as p;g=[];s.setup(p.Path(tempfile.mkdtemp())/"h"/"e","https://x",7,lambda n,v:g.append(n));sys.exit(g.index(s.SYNC_KEY)<g.index(s.ENCRYPTION_KEY))' | exit 0 | exit 1 | preprocess-pipeline/scripts/setup_career_sync_keys.py:56 | none |
| D-02 | preprocess-pipeline/src/recommend/career_sync.py:51 | 정확성 | label:regex-gate-false-negative | `tokens` 를 빼려던 제외가 대소문자를 안 가려 `tokenString: 값`, `tokenSalt=값`, `refreshTokenStore=값` 까지 통과함. 직전 9a265e7d 는 잡았고 그 앞 8f77d47 은 못 잡았음. C-01 과 같은 비교 지점(8f77d47)을 써서 회귀로 세지 않음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 설계 7절의 token 에 속하는 이름인데 값이 올라가고 뺀 건수는 0. 서버는 암호화해 저장함 | 높음 | 제외를 `s` 뒤에 글자가 없을 때로 좁히고 시험 행 추가 | PYTHONPATH=preprocess-pipeline/src python3 -c 'import sys,tempfile,pathlib as p;from recommend.career_sync import collect;d=p.Path(tempfile.mkdtemp());[((d/n).parent.mkdir(exist_ok=True),(d/n).write_text(t)) for n,t in {"entries/a.md":"tokenString: q1w2e3r4t5","jds/a.md":"x","priorities/common-map.json":"{}"}.items()];e=d/"p";(e/"entries").mkdir(parents=True);(e/"entries/a.md").write_text("x");sys.exit(collect(d,e).secrets!=1)' | exit 0 | exit 1 | preprocess-pipeline/src/recommend/career_sync.py:51 | none |
| D-03 | preprocess-pipeline/src/recommend/career_sync.py:53 | 정확성 | label:regex-gate-false-positive | «암호는 AES-256-GCM 으로» 처럼 방식을 적은 글과, `토큰:` 이나 `비밀번호:` 제목 다음 문단이 `Redis7cluster`, `spring-boot3` 로 시작하는 글이 비밀값으로 걸림. 사람이 정한 7절 범위대로의 동작이라 회귀로 세지 않음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 그 파일이 통째로 빠지고 서버의 앞 버전도 지워짐(R-07). 작성자 실측으로 지금 기록에서는 0건 | 높음 | 다음 줄 값은 빈 줄을 건너뛰지 않게 하고, 알고리즘 이름은 제외 | — | — | — | — | none |
| D-04 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/CareerProfileJdbcStore.kt:54 | 근본성 | DT7 | 같은 원인이 남음. 커리어 파일의 올린 시각은 여전히 `LocalDateTime.now()`(UTC). 프로필 화면에 한국 시각인 동기화 시각과 나란히 나옴 | 🟡 | 성능·손해 | 기존 | 아니오 | 한국 시각 0시~9시에 올리면 화면에 전날 날짜로 보임. `src/main` 의 다른 `LocalDateTime.now()` 도 UTC 로 저장됨 | 높음 | 이 줄을 DB 한국 시각으로 바꿈. 전체는 API 컨테이너에 `TZ` 를 고정하는 별도 작업으로, 이미 쌓인 값의 이동까지 함께 정함 | — | — | — | — | none |
| D-05 | preprocess-pipeline/scripts/setup_career_sync_keys.py:38 | 표준 | LA11 | `gh secret set` 실행에 시간 제한이 없음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 네트워크가 멈추면 끝없이 기다림. 사람이 앞에서 한 번 돌리는 스크립트라 바로 보이고 끊을 수 있음 | 높음 | `timeout=60` 을 주고 `TimeoutExpired` 도 `SyncError` 로 바꿈 | — | — | — | — | none |
| D-06 | .github/workflows/deploy-api.yml:148 | 정확성 | label:env-or-local-state-assumed | 비밀이 아닌 회원 번호를 secret 으로 넣음. GitHub 는 로그에서 secret 값과 같은 글자를 모두 `***` 로 가려, 번호가 한두 자리면 배포 로그의 포트와 태그 숫자도 가려짐 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 배포는 되지만 실패 때 로그를 읽기 어려움. 실제 번호와 가림 결과는 확인 못 함 | 중간 | GitHub 변수(`gh variable set`, `vars.`)로 옮김 | — | — | — | — | none |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| C-01 | 고침 | 지난 회차의 재현 명령이 지금 head 에서 exit 0. 같은 종류도 직접 돌려 모두 잡힘: 줄바꿈이 CRLF 인 것, 빈 줄을 낀 것, 코드 블록 안의 값(언어 표시 있음과 없음). `career_sync.py:58` |
| C-02 | 고침 | 지난 회차의 재현 명령이 지금 head 에서 exit 0. 그 행이 든 나머지 셋(`PRIMARY_KEY`, 표의 `tokens`, `tokenizer`)도 안 걸림. 좁힌 결과 `DATA_GO_KR_KEY=`, `OPENDART_KEY=`, `SSH_KEY=` 는 다시 통과함. 7절 «위에 없는 이름은 잡지 않음» 과 8f77d47 의 동작 그대로라 새 지적으로 세지 않음. 새로 생긴 좁은 문제는 D-02, D-03 |
| R-01 | 수용 | 사람 결정 2026-12-31 팝업(수용 열쇠 accept:e46845fe1adb). 원장 `docs/findings/shards/2026-12-30-b0e7d8200c89.jsonl`, 범위는 career-sync.md 7절 |

## 3. 범위 밖 (안 본 것)

- 확인 불가: 운영 nginx 의 HTTP 차단과 본문 한도. 저장소에 nginx 설정이 없음. 설계 6절이 키를 넣기 전에 확인하라고 한 항목이라 사람이 확인해야 함.
- 확인 불가: `appleboy/ssh-action` 이 값을 서버에 넘기는 방식(원격 셸 인자로 보이는지). 네트워크가 막혀 소스를 못 봄. `API_ENV_PROD` 등이 이미 쓰는 같은 길임.
- 확인 불가(test-health): 종료 3, 시험 블록 0개로 읽음. 확인 불가(뮤테이션): 종료 4, 기록 없음.
- gradle 시험은 다시 돌리지 않음(작성자 증거 사용). 파이썬은 사본에서 `test_setup_career_sync_keys` 9건만 돌려 통과.
- R-03~R-13 은 후속이라 판정하지 않음. `career-sync-rereview-3.md` 는 참고만 함.
- 대상 밖에서 연 파일: `AesCareerCipher.kt`, `CareerSyncProperties.kt`, `CareerSyncKeyFilter.kt`, `CareerSyncSecurityConfig.kt`, `application.yml`(빈 secret 때 기동), 다른 배포 워크플로(같은 compose 사용), `CareerProfileService.kt`, `CareerProfileSection.tsx`, `JobPreferenceJdbcStore.kt`(같은 시각 원인).

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226134643039663231353532623865363866225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6361726565722d73796e632d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2234653763636464626636613430646337303037633464323336626438656236333239366432353930227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2238663737643437386535653162306264386537656261313430636337626631326330383266336634227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231616361646366396235653739306232646366373466613634663362326433336537633334636465227d2c2234223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2236333034383261623432303437346438646236336135363730393639386535383130393366636230227d7d7d -->

<!-- devkit:reviewed-head 630482ab420474d8db63a56709698e581093fcb0 -->
