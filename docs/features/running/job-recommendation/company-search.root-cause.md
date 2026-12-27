# Root-cause chain — 회사 조건 검색이 요청마다 회사 전체 원본을 다시 읽어 회사 수만큼 느려짐

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 직원 수, 매출, 연봉, 도메인 조건을 고른 공고 검색의 처리 시간이 회사 수에 비례해 늘어남 |
| Direct cause | `PostingIdResolver.kt#companyPostings` 가 검색마다 `findAll` 로 회사 전체 원본을 읽고 `CompanyBriefReader` 로 해석 |
| Enabling structure | 대표값을 저장하지 않고 원본에서 계산하며, 계산한 값을 보관하는 자리가 없음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/PostingIdResolver.kt#companyPostings` |
| Fixed layer | Enabling structure |
| Clause | DA25 |
| Changed files | `hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyBriefCatalog.kt` · `hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/PostingIdResolver.kt` |
| Measured | 임시 DataJpaTest 로 검색 1회의 원본 조회와 해석 시간(데스크탑, 중간값, 회사 1,000곳, 회사당 10KB) · 311ms → 1µs 미만(보관 중, 만료 뒤 첫 호출은 그대로) |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "companyQuery.findAll()\|briefReader\." hirelog-api/src/main/kotlin` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobCardReader.kt:56 | Left | 화면에 보이는 공고의 회사만 읽어 회사 수와 무관 |
| hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyComparisonReader.kt:28 | Left | 회사 한 곳만 읽음 |
| hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureService.kt:139 | Left | 검색 요청 경로가 아닌 추천 재료 계산 |
