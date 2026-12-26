# 합동 리뷰 1회차: OpenDART 사업보고서의 재무와 직원

- 리뷰어 실행: a48d506e021c71b43 · a857430e924149ebb · a48c5e2227b2051f5
- 검토 커밋: e42a902 (origin/develop 대비)
- 출처별 건수: 코드 5, 정합성 4, QA 5 = 14건. 겹친 것을 합쳐 12건

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 공시 회사의 실제 재무와 평균 급여를 모아 상세에 따로 보여주고, 요약에서 추정값보다 먼저 쓰려는 변경 |
| 사람 요약 | 금융위에서 확인한 법인의 사업보고서를 모아 회사 상세와 공고 요약에 씀 <br> 파이썬 수집기, 회사 조회 API, 회사 상세 화면, 수집기 배포 설정을 건드림 |
| 발견 | 12개 (막음 1, 후속 5, 사소 6) |
| 위험(LLM) | medium. DB 구조 변경이 없고 출처별로 따로 저장함. 다만 직원 표를 잘못 읽으면 틀린 인원이 화면에 나가고, 요약에서 DART 가 앞서 공고 화면까지 감. 장애 판정 코드는 세 출처가 함께 씀 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| S1 | preprocess-pipeline/src/crawl/gov_runner.py:92 | 정합성 | label:error-swallowed-silently | 보고서 없음을 다른 실패로 세어 재무나 직원 항목이 사라져도 `DART_SCHEMA_CHANGED` 가 안 뜨고, 네 번째 실패부터는 `DART_FAILED` 도 저절로 풀림 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | 보고서 없음 4곳과 직원 항목이 빠진 3곳이면 `DART_FAILED` 만 뜸. 네 번째 실패면 그것도 풀림 | 정합성+QA(Q1, 후속) |
| C1 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyStaffTable.kt:33 | 정확성 | label:output-format-assumption-wrong | 모든 행 이름이 합계 목록에 들면 전부 더해 인원이 두 배가 됨 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | «전사 남 3, 전사 여 2, 성별합계 남 3, 성별합계 여 2»면 10명. 표본 120곳에는 없는 모양 | 코드+정합성(S2) |
| C2 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyStaffTable.kt:17 | 정확성 | CS14 | 인원 칸을 못 읽으면 0 으로 바꿔 그 행을 버리고 나머지만 온전한 값처럼 보여줌 | 후속 | 성능·손해 | 이 변경 | 아니오 | 중간 | — | 코드 |
| C3 | hirelog-web/src/components/company/CompanyDisclosureSection.tsx:85 | 정확성 | label:required-state-not-designed | 새 웹이 옛 API 응답을 받으면 회사 상세 전체가 오류 화면이 됨 | 후속 | 성능·손해 | 이 변경 | 아니오 | 중간 | — | 코드 |
| Q2 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyStaffTable.kt:23 | QA | label:output-format-assumption-wrong | 한 해 응답에 결산일이 둘이면 인원을 더하고 결산일은 첫 줄 것을 씀 | 후속 | 버그·장애 | 이 변경 | 아니오 | 중간 | 파이오링크 직원 4줄 앞에 결산일만 2025-06-30 인 4줄을 더하면 434명이 아니라 868명. 결산일이 둘인 모양은 롯데리츠의 실제 응답 | QA |
| C4 | preprocess-pipeline/src/crawl/gov_runner.py:217 | 유지보수성 | CS35 | 고친 함수 `judge_gov` 가 49줄로 늘어 40줄 잣대를 넘음 | 후속 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 |
| Q3 | preprocess-pipeline/src/crawl/dart_lookup.py:58 | QA | label:failure-or-absence-reported-as-value | 최근 해에 직원만 있고 재무가 비면 앞 해 재무를 읽지 않음 | 사소 | 버그·장애 | 이 변경 | 아니오 | 중간 | 2025 재무만 자료 없음, 2024 재무 있음이면 재무 0줄 | QA |
| Q4 | preprocess-pipeline/src/crawl/dart_client.py:66 | QA | label:precondition-check-missing | 직원은 회사 번호로 거르는데 재무는 안 거름. 직원만 남의 값이면 보고서 없음으로 보임 | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | 지어낸 입력. 파이오링크를 물어 삼성전자 응답이 오면 그대로 저장 | QA |
| Q5 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyStaffTable.kt:47 | QA | label:precondition-check-missing | 합친 평균만 범위를 보아 한 줄만 천원 단위면 통과함 | 사소 | 버그·장애 | 이 변경 | 아니오 | 높음 | 지어낸 입력. 10명 70,000,000 과 10명 50,000 이면 35,025,000 | QA |
| S3 | docs/features/running/job-recommendation/company-info.md:216 | 정합성 | label:doc-claim-contradicts-code | 금융사는 모두 매출액이 없는 것처럼 적힘. 카카오뱅크는 있음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 |
| S4 | hirelog-web/src/utils/companyInfo.ts:105 | 정합성 | label:doc-claim-contradicts-code | DART 에 번호가 비어 있어도 «법인번호가 금융위와 달라»라고 함 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성 |
| C5 | preprocess-pipeline/src/crawl/dart_lookup.py:22 | 표준 | C12 | 새 docstring 이 «저장한다», «덮지 않는다»로 끝남 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 |

<!-- devkit:reviewed-head e42a9028dcad9dfda7e9201b48f4da2ed3e91d8c -->

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226134386435303665303231633731623433222c226138353734333065393234313439656262222c226134386335653232323762323035316635225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061343864353036653032316337316234333a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061383537343330653932343134396562623a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061343863356532323237623230353166353a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f636f6d70616e792d646172742d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2265343261393032386463616439646664613765393230316234386634646132656433653931643863227d7d7d -->
