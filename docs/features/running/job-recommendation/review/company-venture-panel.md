# 합동 리뷰 1회차: 벤처기업명단

- 리뷰어 실행: afbee331456e6ba3d · a77f63e2634298da5 · a4fafeb91efbfb74c
- 검토 커밋: 4e5972e (origin/develop 대비)
- 출처별 건수: 코드 5, 정합성 4, QA 10 = 19건. 겹친 것을 합쳐 12건

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 사업자번호가 없는 벤처기업명단에서 이름, 시군구, 대표자의 성으로 같은 회사만 골라 확인 유형과 유효 기간을 보여주고, 불확실하면 비움 |
| 사람 요약 | 회사 상세에 벤처 확인 유형과 유효 기간을 보여주려고 정부 명단을 한 달에 한 번 대조함 <br> 수집기의 새 출처(venture_client, venture_lookup), API 회사 상세 조회, 웹 회사 상세 화면 |
| 발견 | 12개 (막음 1, 후속 6, 사소 5) |
| 위험(LLM) | medium. 이름으로 회사를 가려 다른 회사의 정보를 사실처럼 보여줄 수 있음. 인증, 결제, 데이터 삭제는 건드리지 않음 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| C-01 | preprocess-pipeline/src/crawl/venture_lookup.py:35 | 정확성 | label:failure-or-absence-reported-as-value | 대표자를 모를 때 지역만 보고 저장한 줄이, 나중에 대표자의 성이 다르다고 밝혀져도 남음. 새 명단의 다른 회사 줄과 섞일 수도 있음 | 막음 | 버그·장애 | 이 변경 | 아니오 | 중간 | 원티드 ownerName 없이 `최**` 줄을 저장한 뒤 ownerName 을 `김가` 로 바꾸고 다시 찾으면 `최**` 줄이 unchanged=True 로 돌아옴 | 코드+정합성(S2, 후속)+QA(Q1, 막음) |
| C-02 | preprocess-pipeline/src/crawl/venture_client.py:69 | 정확성 | label:error-swallowed-silently | CSV 형식이 깨지면 `csv.Error` 를 아무도 잡지 않아 장애 기록 없이 회차가 죽음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | 닫히지 않은 따옴표 뒤로 5,000줄이면 `_csv.Error: field larger than field limit` | 코드 |
| C-03 | preprocess-pipeline/src/crawl/venture_lookup.py:110 | 정확성 | label:stale-doc-after-change | 새 명단에서 같은 확인서를 다시 찾아도 기준일, 근거, 종료일을 옛 값으로 둠 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | 2027-05-21 명단에서 같은 줄을 찾으면 listed_on 이 2026-05-21 로 남음 | 코드+정합성(S3)+QA(Q4) |
| C-04 | preprocess-pipeline/src/crawl/venture_lookup.py:48 | 정확성 | label:falsy-or-empty-value-mishandled | 한 회사의 옛 확인서와 새 확인서가 함께 있으면 여러 회사로 보고 비움 | 후속 | 성능·손해 | 이 변경 | 아니오 | 중간 | 알에프코어(2024-05-24, 2026-03-03 두 줄)는 SEVERAL_MATCHED | 코드+정합성(S1)+QA(Q5) |
| Q2 | preprocess-pipeline/src/crawl/gov_runner.py:269 | QA | label:required-state-not-designed | `VENTURE_SCHEMA_CHANGED` 가 새로 저장한 회사가 있어야만 풀림 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | 구조 변경 뒤 다음 회차가 NOT_LISTED 뿐이면 열린 채 남음(지어낸 입력) | QA |
| Q3 | preprocess-pipeline/src/crawl/venture_client.py:100 | QA | label:output-format-assumption-wrong | 열 이름은 그대로인데 업체명을 가린 명단이면 모두 NOT_LISTED 가 되고 장애가 없음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | 업체명을 가린 명단으로 20곳을 찾으면 NOT_LISTED 20, 장애 0(지어낸 입력) | QA |
| Q6 | preprocess-pipeline/src/crawl/venture_lookup.py:74 | QA | label:failure-or-absence-reported-as-value | 대표자를 모르면 이름과 시군구만으로 저장하는데 화면이 알려주지 않음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | 줄마다 자기 줄을 뺀 명단에서 찾으면 대표자를 모를 때 45건(0.11%), 성을 알 때 14건(0.04%)이 다른 줄로 저장됨 | QA |
| C-05 | preprocess-pipeline/src/crawl/gov_runner.py:72 | 표준 | CS29 | `stopped` 와 `GovApiStoppedError` 의 설명이 키나 한도 문제만 말함 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 |
| S4 | preprocess-pipeline/src/crawl/venture_client.py:67 | 정합성 | label:doc-claim-contradicts-code | 구조가 바뀌면 한 회차에 파일을 3번 받음. 설계는 한 번 | 사소 | 성능·손해 | 이 변경 | 아니오 | 높음 | 열 이름 하나를 바꾸고 20곳을 찾으면 요청 9번 | 정합성+QA(Q7) |
| Q8 | preprocess-pipeline/src/crawl/venture_lookup.py:99 | QA | label:output-format-assumption-wrong | 대표자 칸의 직함을 성으로 읽음 | 사소 | 성능·손해 | 이 변경 | 아니오 | 높음 | «공동대표 김가나»가 명단의 `공**` 과 맞음(지어낸 입력) | QA |
| Q9 | docs/features/running/job-recommendation/company-info.md:241 | QA | label:doc-claim-contradicts-code | «12쌍»이 이 코드로 세면 15쌍 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA |
| Q10 | preprocess-pipeline/src/crawl/gov_runner.py:247 | QA | label:trigger-classifier-misfire | 다시 확인한 회사만 있어도 «확인한 곳이 없음» 장애를 냄 | 사소 | 성능·손해 | 기존 | 아니오 | 높음 | 다시 확인 10, NO_EVIDENCE 10 이면 `VENTURE_MATCH_LOW` | QA |

## 3. 처리

- Q10 은 고치지 않음. 앞 PR 에서 정한 동작이고 시험이 못박고 있음(`test_새_값이_없어도_끝까지_읽었으면_조회_실패만_푼다`). 다시 확인한 회사만으로 풀면 새 회사를 하나도 확인하지 못하는 고장이 가려짐
- 나머지 11건은 다음 커밋에서 고침

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226166626565333331343536653662613364222c226137376636336532363334323938646135222c226134666166656239316566626662373463225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061666265653333313435366536626133643a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061373766363365323633343239386461353a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061346661666562393165666266623734633a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f636f6d70616e792d76656e747572652d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2234653539373265393135636438323730353066313838366235353836653461313466393038393666227d7d7d -->
<!-- devkit:reviewed-head 4e5972e915cd827050f1886b5586e4a14f90896f -->
