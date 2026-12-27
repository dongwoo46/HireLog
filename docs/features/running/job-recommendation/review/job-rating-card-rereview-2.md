# 재리뷰 3회차: 공고 평점, 저장 4단계, 카드와 필터

- 검토 범위: 5df9237..aadcce6(수정 커밋 32fb914)과 앞 회차가 열지 않은 파일(U2)
- 검토 커밋: aadcce6
- 리뷰어 실행: aa85aa7c723d71dcc · a7f4f1e7db93c47c8

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 되살릴 수 없는 행동 기록이 틀리지 않게 하고, 조건이 바뀐 직후 앞 목록의 커서를 쓰지 않게 하는 수정 |
| 사람 요약 | 공고를 연 기록을 상세 화면이 아니라 링크를 누를 때 남기고, 다음 쪽 읽기에 조건 확인을 더함 <br> 웹의 카드, «내 공고» 항목, 평가 화면, 행동 기록 훅, 검색 훅 |
| 수정 지킴 확인 | N1 은 지키는 시험이 있음. N2 와 R1 은 시험이 없고(R3) 메인 세션이 브라우저로 확인 |
| 뮤테이션 | 못 잼. 실행 기록 없음 |
| 발견 | 중복 제거 전 8개, 후 7개(막음 2, 후속 3, 사소 2). 지난 행 3개는 모두 고침 |
| 위험(LLM) | medium. 화면은 열리지만 오른쪽 단추로 새 탭을 연 기록이 사라짐. 나중에 되살릴 수 없는 자료임 |

S1 은 리뷰어가 아니라 메인 세션의 화면 확인에서 나옴. 가짜 API 와 지어낸 공고로 Chromium 에서 재었음.

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | confidence | 재현 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| N4 | hirelog-web/src/hooks/useJobEvents.ts:53 | 정합성 | label:doc-claim-contradicts-code | 주소에 from 만 있으면 이미 기록했다고 봐서, 오른쪽 단추 메뉴의 «새 탭에서 열기»나 복사한 주소로 연 상세의 OPENED 가 안 남음 | 🔴 | 성능·손해 | 이번 수정 | 예 | 설계의 «OPENED = 상세를 엶»이 빠지고 나중에 만들 수 없음. 5df9237 은 이 경우도 남겼음 | 높음 | 브라우저로 /jd/3?from=LIST 를 새 탭에 열면 OPENED 0건 | 코드+정합성 |
| S1 | hirelog-web/src/pages/JobSummaryListPage.tsx:48 | 정확성 | label:ui-element-obscured | 목록 맨 위에서 정렬 선택이 고정된 «내 저장/지원 공고» 단추에 가려 768, 1024, 1280px 에서 눌리지 않음. 1440px 는 일부만 가림 | 🔴 | 버그·장애 | 이 변경 | 예 | develop 은 정렬이 필터 창 안에 있어 가려지지 않음 | 높음 | 로그인하고 1280px 로 /jd 를 열어 정렬을 누름. 세 지점 모두 «내 저장/지원 공고»가 눌림 | 화면 확인 |
| R3 | hirelog-web/src/hooks/useJobSearch.ts:98 | 회귀 시험 | TT8 | R1 고침과 N2 고침(useJobEvents.ts:57)을 지키는 시험이 없음 | 🟡 | 동작 무관 | 이번 수정 | 아니오 | 두 조건을 지워도 시험이 알아채지 못함 | 높음 | — | 코드 |
| R4 | hirelog-web/src/components/jobs/PreferenceHint.tsx:13 | 표준 | FE13 | 내 기준을 useJobPreference 와 여기 두 곳에서 읽고 공용 조회 층을 거치지 않음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 읽는 법을 바꿀 때 두 곳을 고쳐야 함 | 중간 | — | 코드 |
| R5 | hirelog-web/src/components/common/Modal.tsx:62 | 표준 | FE30 | 닫기 단추에 아이콘만 있고 이름이 없음 | 🟡 | 성능·손해 | 기존 | 아니오 | 화면 낭독기로는 무슨 단추인지 알 수 없음 | 높음 | — | 코드 |
| R6 | hirelog-web/src/components/profile/JobPreferenceSection.tsx:97 | 표준 | CS25 | 새 함수가 70줄로 기준 40줄을 넘음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 대부분 칸을 늘어놓은 화면 코드 | 높음 | — | 코드 |
| N5 | hirelog-web/src/components/jobs/MyJobItem.tsx:46 | 정합성 | label:doc-claim-contradicts-code | /jd 의 «내 공고 보드»에서 BOTH 와 UNKNOWN 이 그대로 보임 | 🟢 | 동작 무관 | 기존 | 아니오 | 이 짧은 목록이 설계의 «카드»에 드는지는 불분명 | 높음 | — | 정합성 |

N4 는 코드 리뷰어의 R2 와 같은 결함이라 한 행으로 합침.

## 3. 재리뷰: 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| N1 | 고침 | useJobEvents.ts:37-47 이 누를 때와 가운데 단추에서 화면, 순서, 정렬을 기록. 브라우저에서 Cmd 클릭과 가운데 단추 모두 확인 |
| N2 | 고침 | useJobEvents.ts:53, 57. 브라우저에서 새로고침, 뒤로, 앞으로 뒤에도 1건 |
| R1 | 고침 | useJobSearch.ts:98 이 목록의 조건과 지금 조건이 다르면 읽지 않음. 브라우저에서 새 조건에 옛 커서를 쓴 요청 0건 |
| U2 | 고침 | 두 리뷰어가 맡은 33개 파일을 모두 끝까지 엶 |

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226161383561613763373233643731646363222c226137663466316537646239336334376338225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061613835616137633732336437316463633a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959cc2b7eca780eb829c20c2abed9995ec9db820ebaabb20ed95a8c2bb20ed8c8cec9dbceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061376634663165376462393363343763383a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959cc2b7eca780eb829c20c2abed9995ec9db820ebaabb20ed95a8c2bb20ed8c8cec9dbceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d726174696e672d636172642d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2233386337343130636464373963363634323362646261336365653962363566363538613136626165227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2235646639323337643538343264336339626532346236643366353064363637313039306634626536227d2c2233223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2261616463636536623135653731613361376133313062366230633931333065343063373163366131227d7d7d -->
