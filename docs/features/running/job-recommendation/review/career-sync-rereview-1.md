# 합동 리뷰 2회차: 커리어 동기화 2·3단계와 1단계 막는 지적 판정

- 검토 커밋: 8f77d47 (83004fe 대비)
- 리뷰어 실행: ab00998e8153536a1 · aa0d5503388574917 · a2d88806c5c85009f · a508bd36f67d44697

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 맥북이 하루 한 번 바뀐 기록만 올리고 커리어 파일을 만들며, 멈추면 알림 |
| 사람 요약 | 맥북 기록을 자동으로 서버에 올리고 멈추면 알리게 함<br>동기화 스크립트, 새 테이블 V50, 매시 감시, 프로필의 동기화 시각 |
| 위험(LLM) | high. 개인 기록을 맥북 밖으로 보내고 서버 기록 삭제와 새 마이그레이션이 함께 들어감 |
| 발견 | 13개 (🔴 1 · 🟡 9 · 🟢 3). 겹친 것을 합치기 전 27개(코드 7, 정합성 4, QA 11, 보안 5) |
| 머지 판정 | 불가. R-01, R-02 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| R-01 | preprocess-pipeline/src/recommend/career_sync.py:40 | label:regex-gate-false-negative | 비밀값 검사가 백틱, 굵게, 표 칸, 값 뒤 마침표, `SECRET_KEY=`, Bearer 같은 흔한 표기를 놓침 (판정 갈림: 보안 🟡) | 🔴 | 버그·장애 | 이번 수정 | 아니오 | 설계 7절의 «올리지 않는다» 가 깨지고 뺀 건수도 0 으로 나옴 | 코드+정합성+QA+보안 |
| R-02 | hirelog-api/src/main/kotlin/com/hirelog/api/career/presentation/controller/CareerSyncController.kt:52 | label:doc-claim-contradicts-code | 목록에 null 이 섞이면 예외 문구에 파일 경로 전체가 실려 로그와 응답에 나감 | 🟡 | 성능·손해 | 이번 수정 | 예 | 파일 이름도 업무 내용이라 암호화하는 설계와 어긋남 | 정합성+보안 |
| R-03 | preprocess-pipeline/scripts/sync_career_documents.py:125 | label:required-state-not-designed | 커리어 파일 만들기·올리기만 계속 실패해도 동기화 시각은 갱신되고 알림이 없음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 추천 재료가 멈췄는데 정상으로 보임 | 코드+정합성+QA |
| R-04 | hirelog-api/src/main/kotlin/com/hirelog/api/career/infra/persistence/jdbc/CareerDocumentJdbcStore.kt:34 | label:required-state-not-designed | 멈춤 판정이 모든 회원 행을 봐 기능을 끄거나 회원을 바꾸면 알림이 안 닫힘 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 설정을 바꿀 때만 생김 | 코드+QA |
| R-05 | preprocess-pipeline/src/recommend/career_sync.py:115 | label:required-state-not-designed | 커리어 파일을 다시 만들지 정하는 해시에 모델 값, 형식 판, 서버 주소, 빠진 공고가 없음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 모델이나 서버를 바꾸면 옛 파일에 머묾 | 코드+QA+정합성 |
| R-06 | hirelog-api/src/main/kotlin/com/hirelog/api/career/application/CareerSyncService.kt:42 | label:required-state-not-designed | 20% 를 종류 구분 없이 전체로 계산하고, 대량 이름 변경은 풀 방법이 없음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 작은 종류는 통째로 지워지고 큰 정리는 매일 거절됨 | QA |
| R-07 | preprocess-pipeline/src/recommend/career_sync.py:87 | label:required-state-not-designed | 비밀값 모양으로 빠진 파일은 서버의 앞 버전도 지워지고 어느 파일인지 알 수 없음 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 과잉 판정이면 서버 사본이 조용히 사라짐(맥북 원본은 남음) | QA |
| R-08 | preprocess-pipeline/scripts/sync_career_documents.py:43 | label:env-or-local-state-assumed | 무인 작업이 판을 고정하지 않은 패키지를 내려받아 실행함 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 시험 안 한 판이 개인 기록과 키가 있는 맥북에서 돎 | 코드+보안 |
| R-09 | preprocess-pipeline/scripts/sync_career_documents.py:98 | label:test-only-pure-layer-not-wiring | `build_profile_file` 과 `main` 을 부르는 시험이 없음 (실제 생성은 2026-12-30 손으로 1회 확인) | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 인자나 순서가 틀려도 시험은 초록 | 코드+QA |
| R-10 | preprocess-pipeline/src/recommend/career_sync.py:105 | label:required-state-not-designed | 1MB 초과 파일 하나로 동기화 시각이 멈춰 7일 뒤 거짓 알림 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 지금 300KB 넘는 파일은 없음 | QA |
| R-11 | /Users/dongwoo/career-log/bin/daily.sh:30 | label:env-or-local-state-assumed | launchd 가 바탕화면을 못 읽을 수 있음. 2026-12-30 실측: bash 는 거절, 실제 경로인 python3→uv 는 읽힘 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | homebrew python 의 접근 권한에 기댐 | QA |
| R-12 | preprocess-pipeline/src/recommend/career_sync.py:162 | label:doc-claim-contradicts-code | 끊긴 링크나 모르는 경로 응답은 파일 이름이 든 traceback 이 맥북 로그에 남고, 빈 common-map.json 은 그대로 올라감 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 드문 입력 | QA+보안 |
| R-13 | preprocess-pipeline/scripts/sync_career_documents.py:59 | label:precondition-check-missing | 키 파일 권한을 확인하지 않고, 화면의 동기화 시각 문구에 시험이 없음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 키 파일을 만드는 스크립트에서 권한을 정하면 됨 | 코드+보안 |

## 2-1. 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P1 | 고침 | `CareerSyncControllerTest` 가 API 세 개를 모두 부름 (코드, 정합성, QA 일치) |
| P2 | 고침 | 본문 null 과 목록 속 null 이 400. `rejectsBrokenBody` 통과. 고치며 생긴 것은 R-02 |
| P3 | 고침 | 옛 키 행을 20% 계산에서 빼고 지움. `replacesRowsAfterKeyChange` 통과 |

## 3. 처리

R-01, R-02 는 같은 브랜치에서 고침. R-03~R-13 은 후속.

R-01, R-02 는 시험을 먼저 추가해 실패를 확인한 뒤 고침. 고친 뒤 확인: `--tests '*Career*' '*Incident*' '*ArchitectureTest'` 107건 실패 0, 파이썬 21건 통과, 실제 기록에서 빠진 파일 0건. 전체 API 시험은 안 돌림(데스크탑 연결 안 됨). 고친 것의 독립 확인은 아직 안 함.

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22ec958820ec97b020eb8c80ec8381222c2266696c6573223a5b22696e636964656e742f646f6d61696e2f496e636964656e744b696e642e6b74222c227265636f6d6d656e642f70726573656e746174696f6e2f636f6e74726f6c6c65722f43617265657250726f66696c65436f6e74726f6c6c65722e6b74222c22686972656c6f672d6170692f7372632f6d61696e2f7265736f75726365732f64622f6d6967726174696f6e2f5635305f5f6372656174655f6361726565725f73796e635f73746174652e73716c222c2270726570726f636573732d706970656c696e652f7372632f7265636f6d6d656e642f6361726565725f73796e632e7079222c2270726570726f636573732d706970656c696e652f736372697074732f73796e635f6361726565725f646f63756d656e74732e7079225d2c2272756e73223a5b226162303039393865383135333533366131222c226161306435353033333838353734393137222c226132643838383036633563383530303966222c226135303862643336663637643434363937225d2c2274617267657473223a5b22696e636964656e742f646f6d61696e2f496e636964656e744b696e642e6b74222c227265636f6d6d656e642f70726573656e746174696f6e2f636f6e74726f6c6c65722f43617265657250726f66696c65436f6e74726f6c6c65722e6b74222c227265636f6d6d656e642f6170706c69636174696f6e2f70726f66696c652f43617265657250726f66696c65536572766963652e6b74222c22686972656c6f672d6170692f7372632f6d61696e2f7265736f75726365732f64622f6d6967726174696f6e2f5635305f5f6372656174655f6361726565725f73796e635f73746174652e73716c222c2270726570726f636573732d706970656c696e652f7372632f7265636f6d6d656e642f6361726565725f73796e632e7079222c2270726570726f636573732d706970656c696e652f736372697074732f73796e635f6361726565725f646f63756d656e74732e7079225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6361726565722d73796e632d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2234653763636464626636613430646337303037633464323336626438656236333239366432353930227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2238663737643437386535653162306264386537656261313430636337626631326330383266336634227d7d7d -->
