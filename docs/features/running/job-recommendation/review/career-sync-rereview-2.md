# 재리뷰 3회차: 커리어 동기화 R-01, R-02 판정

- 검토 커밋: 9a265e7 (8f77d47 대비 · head 1acadcf 는 문서만 추가)
- 프로필: consumer
- 리뷰어 실행: a2d7ca6b8bf67bf60

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확 — 비밀값 검사가 놓치던 표기를 잡고, null 섞인 목록의 거절 문구에서 파일 경로를 없앰 |
| 사람 요약 | 비밀값이 든 기록이 서버로 올라가지 않게 검사를 넓히고, 거절 응답과 로그에서 파일 이름을 뺌 <br> 맥북 동기화 스크립트의 비밀값 정규식과 서버 동기화 API 의 null 검사 |
| 리뷰한 렌즈 | 지난 막는 지적 판정 · 수정이 깬 것 · 회귀 시험(파이썬만). 새 결함 사냥은 안 함 |
| 수정 지킴 확인 | 확인 불가(guards-fix 안 돌림 · 통과 아님). 대신 파이썬만 직접 잼: 새 시험 17개를 옛 소스에 돌리면 1개 실패, 새 소스는 전부 통과. Kotlin 시험은 작성자 증거만 있음 |
| 뮤테이션 | 해당 없음(재리뷰 범위 밖) |
| 발견 | 2개 (🔴 1 · 🟡 1). 둘 다 이번 수정이 만든 회귀 |
| 머지 판정 | 불가 예상 — R-01 안 고침, C-01, C-02(회귀). 최종은 `review-verdict` 출력으로 |
| 위험(LLM) | high — 놓친 비밀값이 개인 맥북 밖으로 나가고, 뺀 건수도 0 으로 찍혀 알 수 없음 |
| 한 줄 | 지난 회차가 적은 표기는 모두 잡힘. 같은 종류의 흔한 표기가 남았고, 줄바꿈 꼴은 전에 막던 것이 새로 샘 |

연 대상 파일(Read 로 전체): IncidentKind.kt · CareerProfileController.kt · V50__create_career_sync_state.sql · career_sync.py · sync_career_documents.py · CareerSyncController.kt. C-01, C-02 말고 명백한 🔴 는 없음.

범위 밖에서 연 것: GlobalExceptionHandler.kt, UnreadableBodyExceptionHandler.kt, CareerSyncModels.kt, CareerSyncService.kt 일부(R-02 의 경로가 다른 길로 새는지 확인), career-sync.md 9절(비밀값 기준 확인).

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence | 구조 고침 | 재현 | 기대 | 실제 | 고칠 자리 | 놓친 장치 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| C-01 | preprocess-pipeline/src/recommend/career_sync.py:53 | 정확성 | label:regex-gate-false-negative | 이름 다음 줄에 값을 쓴 꼴(`password:` 줄바꿈 값)을 전에는 막았는데 이제 통과시킴. 값 앞 공백이 줄바꿈을 뺀 8자로 줄어서 생김 | 🔴 | 버그·장애 | 이번 수정 | 예 | 막히던 비밀값이 서버로 올라가고 뺀 건수는 0 으로 나옴 | 높음 | 값 앞에서 줄바꿈 한 번과 들여쓰기, 코드 블록 시작 줄을 허용하고 시험 행 추가 | PYTHONPATH=preprocess-pipeline/src python3 -c 'import sys,tempfile,pathlib as p;from recommend.career_sync import collect;d=p.Path(tempfile.mkdtemp());[((d/n).parent.mkdir(exist_ok=True),(d/n).write_text(t)) for n,t in {"entries/a.md":"password:\n  q1w2e3r4t5","jds/a.md":"x","priorities/common-map.json":"{}"}.items()];e=d/"p";(e/"entries").mkdir(parents=True);(e/"entries/a.md").write_text("x");sys.exit(collect(d,e).secrets!=1)' | exit 0 (8f77d47) | exit 1 (9a265e7) | preprocess-pipeline/src/recommend/career_sync.py:53 | none |
| C-02 | preprocess-pipeline/src/recommend/career_sync.py:50 | 정확성 | label:regex-gate-false-positive | 비밀값이 아닌 `CACHE_KEY=job_v2_list`, `PRIMARY_KEY: idx_user_v2`, 표의 `tokens` 칸 옆 `gpt-4o-mini`, `tokenizer: bge-m3-korean` 이 새로 걸려 파일이 통째로 빠짐 | 🟡 | 성능·손해 | 이번 수정 | 예 | 개발 기록에 흔한 글이라 앞으로 쓰면 그 파일이 안 올라가고 서버의 앞 버전도 지워짐(R-07). 작성자 실측으로 지금 1128개 중 0건 | 높음 | `_KEY` 앞 이름을 비밀 쪽(SECRET, ACCESS, SYNC, ENCRYPTION 등)으로 좁히고 `tokens`, `tokenizer`, `token_bucket` 은 제외 | PYTHONPATH=preprocess-pipeline/src python3 -c 'import sys,tempfile,pathlib as p;from recommend.career_sync import collect;d=p.Path(tempfile.mkdtemp());[((d/n).parent.mkdir(exist_ok=True),(d/n).write_text(t)) for n,t in {"entries/a.md":"CACHE_KEY=job_v2_list","jds/a.md":"x","priorities/common-map.json":"{}"}.items()];e=d/"p";(e/"entries").mkdir(parents=True);(e/"entries/a.md").write_text("x");sys.exit(collect(d,e).secrets!=0)' | exit 0 (8f77d47) | exit 1 (9a265e7) | preprocess-pipeline/src/recommend/career_sync.py:50 | none |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| R-01 | 안 고침 | 지난 회차가 적은 표기(백틱, 굵게, 표 칸, 값 뒤 마침표, `SECRET_KEY=`, Bearer)는 지어낸 값으로 직접 돌려 모두 잡힘. 같은 종류가 남음(값 `q1w2e3r4t5` 로 실측, 모두 통과함): 흔한 이름 `DB_PASS=` `MYSQL_PASS=` `accessKey=` `privateKey=` `credentials:` `비번:` `암호:` `토큰:` / 마크다운과 조사 «백틱 친 password 뒤 는», «비밀번호 는»(띄어 씀), 꺾쇠로 감싼 값 / 값 뒤 괄호 `password: 값(운영)` / 명령 인자 `--password 값`. 과잉 판정은 C-02, 줄바꿈 꼴은 C-01. 계획에 `범위 판정:` 줄이 없어 어디까지 잡을지 한정되지 않음 |
| R-02 | 고침 | CareerSyncController.kt:80 이 고정 문구로만 거절함. `requireNoNulls` 호출은 hirelog-api 에 남지 않음. 본문 해석 실패는 UnreadableBodyExceptionHandler 가 원인 종류만 남김. 시험 `hidesPathsOnNullItem` 이 응답에 파일 이름이 없음을 확인함(작성자 실행 107건 실패 0). 로그는 시험이 없고 코드로 확인함: 핸들러가 찍는 예외 문구가 고정 문구임 |

## 3. 범위 밖 (안 본 것)

- R-03~R-13 은 후속이라 판정하지 않음.
- career-log, problem-log 본문은 열지 않음. «실제 기록 1128개 중 0건» 은 작성자 수치이고 과잉 판정이 없다는 뜻일 뿐, 놓친 비밀값이 없다는 증거는 아님.
- gradle 시험은 다시 돌리지 않음. 파이썬은 `test_career_sync` 17개만 사본에서 돌림.
- test-health: 확인 불가(종료 3, 시험 블록 0개로 읽음).

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226132643763613662386266363762663630225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6361726565722d73796e632d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2234653763636464626636613430646337303037633464323336626438656236333239366432353930227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2238663737643437386535653162306264386537656261313430636337626631326330383266336634227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2231616361646366396235653739306232646366373466613634663362326433336537633334636465227d7d7d -->

<!-- devkit:reviewed-head 9a265e7d9bea -->
