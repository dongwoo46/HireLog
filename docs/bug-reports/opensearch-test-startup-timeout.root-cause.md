# Root-cause chain — OpenSearch 시험 컨테이너가 늦게 떠 API 배포가 멈춤

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 2026-12-26 17:52 Deploy API(실행 51923483982)가 시험 681개 중 1개 실패로 멈추고 이미지 생성과 배포를 건너뜀 |
| Direct cause | `OpenSearchCrudTest.kt:33`의 `opensearch`가 시작 제한을 따로 정하지 않아 Testcontainers 기본값 60초를 씀. 컨테이너는 17:48:04에 시작했고 마지막 로그인 17:48:58에 노드 통신까지 열린 정상 시작 중이었는데, 9200 포트가 열리기 전에 제한에 걸림 |
| Enabling structure | API 시험이 운영 API 서버의 self-hosted runner(`hirelog-api-vnic`)에서 돌아 운영 서비스와 CPU, 디스크를 나눠 씀. 시작 시간이 서버 부하에 따라 달라짐 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-api/src/test/kotlin/com/hirelog/api/common/infra/opensearch/OpenSearchCrudTest.kt#OpenSearchCrudTest` |
| Fixed layer | Direct cause |
| Clause | label:test-env-dependent-flaky |
| Changed files | `hirelog-api/src/test/kotlin/com/hirelog/api/common/infra/opensearch/OpenSearchCrudTest.kt` |
| Measured | 컨테이너 CPU를 0.35개로 줄이고 `./gradlew test --tests '*OpenSearchCrudTest'` · `Timed out waiting for container port to open`으로 실패 → 94초에 시작, 7개 통과 |
| Recurrence |  |
| Why the upper layer stays | 시험을 운영 서버 밖으로 옮기는 일은 배포 방식을 바꾸는 별도 결정. 여기서 늘린 값은 경쟁 조건을 가리는 대기가 아니라 준비 확인의 상한이라, 포트가 열리면 바로 진행하고 정말 안 뜨면 3분 뒤 그대로 실패함 |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `git grep -n -E "PostgreSQLContainer\|KafkaContainer\|GenericContainer\(" -- hirelog-api/src/test` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| hirelog-api/src/test/kotlin/com/hirelog/api/testinfra/PostgresJpaTestBase.kt:30 | Left | PostgreSQLContainer는 기본 제한이 120초이고 같은 실행에서 통과함 |
