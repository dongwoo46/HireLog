# 합동 리뷰 1회차: 국민연금과 회사 화면

- 리뷰어 실행: af3a84705a7b609ab · aaff70473e93d304c · aae87d46ef4cba185
- 검토 커밋: b4b3eb1 (origin/develop 대비)
- 출처별 건수: 코드 8, 정합성 9, QA 15 = 32건. 겹친 것을 합쳐 23건
- 처리 칸은 검토 뒤의 수정이다. 고친 뒤의 독립 재확인은 아직 안 함

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 원티드 회사에 국민연금 인원 추이와 추정 연봉을 붙여 목록과 상세로 보여주는 변경 |
| 발견 | 23개 (막음 6, 후속 8, 사소 9) |
| 위험(LLM) | medium. 틀린 회사 값이 조용히 저장될 수 있던 곳이 있었고, 운영 서버의 국민연금 접속과 V29 적용은 확인 전 |

## 2. 발견 (findings)

| ID | file:line | 렌즈 | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | confidence | 재현 | 출처 에이전트 | 처리 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| S1 | preprocess-pipeline/src/crawl/nps_match.py:72 | 정확성 | label:same-company-match | 시도를 비교하지 않아 이름이 같은 다른 도시 회사의 값이 저장될 수 있음 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성+코드(C1)+QA(Q1) | 고침 |
| Q2 | preprocess-pipeline/src/crawl/nps_client.py:78 | QA | AE21 | 전체 건수보다 적게 읽어도 다 읽은 것으로 봄 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 고침 |
| Q3 | preprocess-pipeline/src/crawl/nps_runner.py:111 | QA | label:retry-policy | 한 회사의 항목만 빠져도 매시간 같은 회사에서 멈춤 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA+정합성(S6)+코드(C3) | 고침 |
| S2 | .github/workflows/deploy-preprocess.yml:111 | 정합성 | label:deploy-image-prune | 이미지 정리 명령 두 곳 중 한 곳만 고침 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침. -a 를 빼고 옛 수집기 이미지는 따로 지움 |
| S3 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanySummaryReader.kt:29 | 정합성 | label:company-list-columns | 원티드 연봉이 있으면 목록에 추정 연봉이 안 나옴 | 막음 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침. 둘 다 표시 |
| C2 | preprocess-pipeline/src/crawl/nps_repository.py:46 | 표준 | AE8 | 다시 찾다 실패하면 확인 못 한 이유가 내부 오류 문구로 바뀌어 API 로 나감 | 막음 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 코드+QA(Q8) | 고침. 수집기와 API 양쪽 |
| Q4 | preprocess-pipeline/src/crawl/nps_match.py:57 | QA | label:same-company-match | 괄호 안 이름을 먼저 찾거나 아예 찾지 않는 경우가 있음 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA+코드(C4) | 고침 |
| Q5 | preprocess-pipeline/src/crawl/nps_lookup.py:97 | QA | label:duplicate-row | 같은 줄이 두 번 오면 값이 두 배 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 고침 |
| Q6 | preprocess-pipeline/src/crawl/nps_lookup.py:97 | QA | label:same-company-match | 주소가 다른 사업장도 합침 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA+QA(Q7) | 고침. 합치지 않고 확인 못 함으로 둠 |
| Q9 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyPensionReader.kt:47 | QA | label:bad-row-isolation | 한 회사의 깨진 값 때문에 목록 전체가 실패 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 고침 |
| Q10 | preprocess-pipeline/src/crawl/nps_lookup.py:33 | QA | label:stale-value | 사라진 사업장의 옛 값을 새로 저장한 것으로 셈 | 후속 | 버그·장애 | 이 변경 | 아니오 | 높음 | — | QA | 고침. 따로 세고 화면 문구를 «마지막으로 찾아봤어요»로 바꿈 |
| S4 | hirelog-web/src/components/company/CompanyRow.tsx:25 | 정합성 | label:estimate-disclosure | 목록과 공고 요약에 추정 연봉의 한계 문구가 없음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 |
| S5 | hirelog-web/src/utils/companyInfo.ts:83 | 정합성 | label:failure-or-absence-reported-as-value | 읽기에 실패한 회사를 아직 읽지 않았다고 표시 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 정합성 | 고침 |
| S7 | .github/workflows/deploy-preprocess.yml:3 | 정합성 | label:deploy-order | API 와 수집기 배포 순서를 지키는 장치가 없음 | 후속 | 성능·손해 | 이 변경 | 아니오 | 높음 | — | 정합성+코드(C5) | 문서에 머지 시각을 적음. 저절로 풀리는 실패라 장치는 안 만듦 |
| C6 | hirelog-web/src/hooks/useCompanies.ts:35 | 표준 | AE24 | 다시 해도 같은 오류까지 자동 재시도 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 고침 |
| C7 | hirelog-web/src/hooks/useNotifications.ts:14 | 유지보수성 | CS17 | 쓰이지 않는 매개변수 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 고침 |
| C8 | preprocess-pipeline/tests/crawl_tests/test_nps_client.py:52 | 표준 | TT7 | 가짜 서버가 아니라 목으로 시험 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 코드 | 열림 |
| S8 | docs/features/running/job-recommendation/company-info.md:62 | 명세 | label:doc-claim-contradicts-code | ESTIMATE 와 판별 상한이 명세에 없음 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | 정합성+정합성(S9) | 고침 |
| Q11 | hirelog-web/src/pages/CompanyListPage.tsx:11 | QA | label:missing-input-validation | 끝을 넘은 쪽과 소수 쪽의 문구가 틀림 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA | 고침 |
| Q12 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyInfoJdbcQuery.kt:58 | QA | label:missing-input-validation | 검색어에 NUL 글자가 있으면 DB 예외 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA | 고침 |
| Q13 | preprocess-pipeline/src/crawl/run_repository.py:41 | QA | label:precondition-check-missing | 한 회차에 같은 종류의 장애가 두 번 오면 실패. 지금 판정 코드는 한 번만 냄 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| Q14 | preprocess-pipeline/src/crawl/nps_match.py:10 | QA | label:output-format-assumption-wrong | 겹친 괄호 이름은 확인 못 함으로 끝남 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
| Q15 | preprocess-pipeline/src/crawl/nps_runner.py:69 | QA | label:failure-or-absence-reported-as-value | 모두 실패한 회차도 성공으로 기록. 장애는 열림 | 사소 | 동작 무관 | 이 변경 | 아니오 | 높음 | — | QA | 열림 |
