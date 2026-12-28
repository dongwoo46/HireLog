# Root-cause chain — Deploy Release 의 API 시험이 메모리 부족으로 실패

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | Deploy Release run 52151640741 의 API 시험 실패. 겹친 저장 요청 DB 테스트의 TimeoutException 과 Gradle Test Executor 1 의 OutOfMemoryError. 배포 전부 건너뜀 |
| Direct cause | hirelog-api/build.gradle.kts 의 시험 태스크에 힙 설정이 없어 시험 JVM 이 Gradle 기본 512MB 로 돎 |
| Enabling structure | 시험 JVM 의 힙이 선언돼 있지 않아 시험이 늘 때 한도에 가까워지는 것이 보이지 않음. ArchUnit 시험(전 클래스 적재)이 더해지며 한도를 넘음 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-api/build.gradle.kts` |
| Fixed layer | Enabling structure |
| Clause | label:env-or-local-state-assumed |
| Changed files | `hirelog-api/build.gradle.kts` · `hirelog-api/src/test/kotlin/com/hirelog/api/testinfra/TestJvmHeapTest.kt` |
| Measured | 데스크탑에서 시험 전체를 한 갈래로 돌리며 GC 로그 측정 · GC 뒤 힙 최대 511/512MB, 전체 GC 379회, 297초 → 776/2048MB, 전체 GC 0회, 145초 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rnE "maxHeapSize\|jvmArgs\|Xmx" --include='*.kts' --include='*.gradle' --include='gradle.properties' .` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
|  |  |  |
