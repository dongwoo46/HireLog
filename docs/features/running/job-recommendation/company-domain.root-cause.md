# Root-cause chain — 회사 도메인이 하는 일과 다르게 나옴

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 카드의 회사 도메인이 틀림. 운영 회사 50곳을 원문과 대조해 도메인이 있는 29곳 중 11곳. 예: AI 회사가 헬스케어, 번역 회사가 핀테크 |
| Direct cause | `CompanyDomainClassifier.classify` 가 모든 태그와 소개글 전체에서 낱말을 셈. 복지 태그(«건강검진지원»), 뒤쪽의 고객사와 수상 이력(«은행»), 영어 단어 속 글자(through 의 hr)도 한 번으로 셈 |
| Enabling structure | 글에서 회사가 하는 일을 말하는 자리를 가리지 않고, 낱말이 어디에 있든 같은 근거로 보는 규칙 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyDomainClassifier.kt#classify` |
| Fixed layer | Enabling structure |
| Clause | label:regex-gate-false-positive |
| Changed files | `hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyDomainClassifier.kt` |
| Measured | 운영 회사 160곳의 원문에 규칙을 돌리고 Claude 가 소개글을 읽어 판정 · 맞음 65, 틀림 28, 애매 5 → 맞음 68, 틀림 11, 애매 5 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rnE "\.tags\|companyTags\|\.description\b" hirelog-api/src/main/kotlin/com/hirelog/api/company hirelog-api/src/main/kotlin/com/hirelog/api/job` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyBriefReader.kt:39 | Left | 소개글의 첫 문장만 그대로 옮김. 낱말로 판정하지 않음 |
| hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyDomainClassifier.kt:28 | Fixed | fulfillment 속 llm |
| hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyDomainClassifier.kt:33 | Fixed | biotech 속 iot |
