# Root-cause chain — 추천 재료가 «성공 1,600건» 으로 기록되는데 표는 비어 있음

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 매시 30분 계산이 `SUCCEEDED`, `changed=1600`으로 남지만 `recommend_feature`는 0행 |
| Direct cause | `RecommendFeatureJdbcStore.upsert`를 트랜잭션 없이 부름. 연결 풀이 `auto-commit: false`라 연결을 돌려줄 때 쓴 값이 버려짐 |
| Enabling structure | 저장소의 DB 시험이 시험 전체를 트랜잭션 하나로 감싸, 같은 연결에서 다시 읽으면 커밋하지 않은 값도 보임 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureWriteService.kt#save` |
| Fixed layer | Enabling structure |
| Clause | DA3 |
| Changed files | `RecommendFeatureWriteService.kt` · `RecommendFeatureService.kt` · `RecommendFeatureCommitDbTest.kt` |
| Measured | `@Transactional`을 지우면 `RecommendFeatureCommitDbTest`가 0행으로 실패하고, 있으면 1행으로 통과 |
| Recurrence | 바깥 트랜잭션 없이 저장하고 다른 연결로 다시 읽는 시험 |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rlE "[jJ]dbcTemplate\.(update|batchUpdate)" hirelog-api/src/main/kotlin` 로 찾은 저장소 5개를 부르는 서비스의 `@Transactional` 확인 |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| CareerProfileService.kt:23 | Left | 이미 트랜잭션 안에서 저장 |
| JobPreferenceService.kt:22 | Left | 이미 트랜잭션 안에서 저장 |
| JobSaveWriteService.kt:15 | Left | 클래스 전체에 트랜잭션 |
| JobRatingWriteService.kt:13 | Left | 클래스 전체에 트랜잭션 |
| JobEventWriteService.kt:24 | Left | 이미 트랜잭션 안에서 저장 |
