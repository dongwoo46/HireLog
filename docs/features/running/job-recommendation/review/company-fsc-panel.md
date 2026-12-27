# 합동 리뷰 1회차: 금융위 기업기본정보와 재무정보

- 리뷰어 실행: aa1558137b1960f8e · a7c993f8e5bd9dc98 · a8d8be38a05252309
- 검토 커밋: a072c72 (origin/develop 대비)
- 출처별 건수: 코드 4, 정합성 6, QA 10 = 20건. 겹친 것을 합쳐 17건

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 국민연금에서 확인한 회사의 금융위 법인과 재무를 따로 저장하고 보여주며, 조회·저장·회차 코드를 출처끼리 함께 쓰게 옮김 |
| 사람 요약 | 회사 상세에 금융위 법인과 연도별 재무, 요약에 영업이익 추가. 국민연금 동작은 옮기기 전과 같음 <br> 수집기의 정부 출처 회차, 회사 조회 API, 회사 목록과 상세 화면 |
| 발견 | 17개 (막음 1, 후속 10, 사소 6) |
| 위험(LLM) | medium. 국민연금 코드까지 옮긴 변경이고 운영 서버의 금융위 접속은 확인 전. 지적은 모두 지어낸 입력이나 드문 응답에서 나옴 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| C1 | preprocess-pipeline/src/crawl/scheduler.py:88 | 표준 | AE10 | 로그 이벤트 이름에 출처를 섞었고, 회차의 실패 로그에는 출처가 없어 어느 출처의 실패인지 모름 | 막음 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드 |
| C2 | preprocess-pipeline/src/crawl/fsc_client.py:69 | 정확성 | label:failure-or-absence-reported-as-value | 항목 검사보다 법인번호 거르기가 먼저라 법인번호 항목이 사라지면 «재무 없음»으로 저장됨 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드 |
| C3 | preprocess-pipeline/src/crawl/fsc_lookup.py:57 | 정확성 | label:metric-measures-wrong-scope | 다시 읽은 값이 그대로여도 새로 저장한 것으로 세어 `FSC_MATCH_LOW` 장애가 가려짐 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드+정합성(S2) |
| Q1 | hirelog-web/src/components/company/CompanyCorporationSection.tsx:103 | QA | label:failure-or-absence-reported-as-value | 외화 재무만 있거나 결산일을 못 읽으면 자료가 있는데도 «재무 자료가 없어요»라고 함 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | `curCd` 가 USD 이거나 `basDt` 가 빈 글자면 finances 가 비고 그 문구가 나옴 | QA+정합성(S1) |
| Q2 | preprocess-pipeline/src/crawl/fsc_lookup.py:32 | QA | label:metric-measures-wrong-scope | 처음 찾을 때 이름과 번호가 맞은 줄에서만 최신 줄을 골라, 이름이 바뀐 법인은 옛 대표자와 주소가 남음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | 같은 법인번호로 20261225 새이름, 20230101 옛이름이면 옛 줄 저장 | QA |
| Q3 | preprocess-pipeline/src/crawl/fsc_lookup.py:74 | QA | label:data-lost-in-migration-or-rewrite | 결산월을 바꾼 해의 결산 두 건 중 하나가 버려짐 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | 2020년 별도 20200331, 20201231 두 줄이면 뒤 줄만 저장 | QA |
| Q4 | preprocess-pipeline/src/crawl/fsc_lookup.py:54 | QA | label:data-lost-in-migration-or-rewrite | 다시 읽은 응답이 더 옛것이거나 비어 있어도 저장한 값을 덮음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | 저장한 2024년 매출 24 에 빈 글자 응답이면 빈 글자가 됨 | QA |
| Q5 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyCorporationReader.kt:59 | QA | label:error-swallowed-silently | 소수, 쉼표, 지수로 온 금액이 기록 없이 비워짐 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | 매출 `123456789.00` 이면 null 이고 요약은 더 옛 값을 씀 | QA |
| Q6 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyCorporationReader.kt:51 | QA | label:failure-or-absence-reported-as-value | 모르는 구분 코드도 «별도»로 적음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | `fnclDcd` 가 110, 120 이 아니면 별도로 나옴 | QA |
| Q7 | preprocess-pipeline/src/crawl/fsc_lookup.py:53 | QA | label:precondition-check-missing | 다시 읽을 때 국민연금 사업자번호와 대조하지 않아 번호를 바로잡아도 남의 법인이 남음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | DB 에서 번호를 999999 로 바꾸고 다시 읽어도 그대로 성공 | QA |
| S3 | preprocess-pipeline/src/crawl/fsc_client.py:15 | 정합성 | label:precondition-check-missing | 화면의 «시장»에 쓰는 항목이 필수 목록에 없어 사라져도 구조 변경으로 알리지 않음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 정합성 |
| C4 | preprocess-pipeline/src/crawl/gov_sources.py:13 | 유지보수성 | label:stale-doc-after-change | 인증키가 디코딩된 값이라는 주의가 옮기면서 사라짐 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 |
| S4 | docs/features/running/job-recommendation/company-info.md:165 | 정합성 | label:stale-doc-after-change | 차단된 IP 로 멈추는 것과 이름 검색 500줄 상한이 설계에 없음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 |
| S6 | hirelog-web/src/utils/companyInfo.ts:109 | 정합성 | label:doc-claim-contradicts-code | 세 번 실패하면 12시간 뒤에 읽는데 문구는 «다음 회차» | 사소 | 동작 무관 | 기존 | 아니오 | 높음 | — | 정합성 |
| Q8 | preprocess-pipeline/src/crawl/fsc_lookup.py:27 | QA | label:missing-input-validation | 국민연금 번호가 비었거나 짧으면 남의 법인도 맞다고 봄. 빈 번호는 국민연금 쪽이 이미 거름 | 사소 | 동작 무관 | 이 변경 | 아니오 | 중간 | 번호 `1`, 법인 번호 1999999999 면 저장됨 | QA |
| Q9 | hirelog-web/src/utils/companyInfo.ts:92 | QA | label:doc-claim-contradicts-code | 금융위에 사업자번호가 비어 있어도 «사업자번호가 달라»라고 함 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA+정합성(S5) |
| Q10 | preprocess-pipeline/src/crawl/fsc_lookup.py:24 | QA | label:duplicated-logic-diverges | 괄호 앞 이름에서 난 이유를 괄호 안 이름의 이유가 덮음. 국민연금은 먼저 난 이유를 남김 | 사소 | 동작 무관 | 이 변경 | 아니오 | 중간 | «가나(라)»에서 라가 너무 많으면 TOO_MANY_CORPORATIONS | QA |

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226161313535383133376231393630663865222c226137633939336638653562643964633938222c226138643862653338613035323532333039225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061613135353831333762313936306638653a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061376339393366386535626439646339383a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f636f6d70616e792d6673632d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2261303732633732353134663839646532633231366539306533656465303562303230306532636335227d7d7d -->

<!-- devkit:reviewed-head a072c72514f89de2c216e90e3ede05b0200e2cc5 -->
