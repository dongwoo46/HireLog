# hirelog-api 데이터 접근
<!-- devkit:pointer
path: ^hirelog-api/src/.*\.kt$
why: 트랜잭션 정책, 커밋 뒤 후처리, QueryDSL, Soft Delete, 중복 방지
-->
<!-- devkit:scope repo-only -->

## 트랜잭션 정책

| 레이어 | 정책 |
|---|---|
| `WriteService` | `@Transactional` |
| `ReadService` | `@Transactional(readOnly = true)` |
| `NotificationWriteService` | `@Transactional(propagation = REQUIRES_NEW)` — 핵심 트랜잭션과 분리 |
| `JobSummaryRequestWriteService.completeRequest/failRequest` | `@Transactional(propagation = REQUIRES_NEW)` — AFTER_COMMIT 리스너에서 호출 |

## 이벤트 기반 후처리 패턴

핵심 트랜잭션 커밋 후 부가 작업(알림, SSE)은 Spring Application Event로 처리.

```
@Transactional 비즈니스 로직
  → eventPublisher.publishEvent(...)  ← 트랜잭션 내에서 발행

    커밋 완료
      ↓
@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)
  → 알림 저장 (REQUIRES_NEW)
  → SSE 전송
```

- `fallbackExecution = true`: 트랜잭션 없이 발행된 경우도 즉시 실행
- 리스너 실패가 핵심 비즈니스에 영향 없음 (try-catch 처리)
- 적용: `JobSummaryLifecycleListener` (Completed/Failed)

## QueryDSL 어댑터 패턴

```kotlin
// 동일 테이블 2번 조인 시 alias 필수
private val reporter = QMember("reporter")
private val reportedMember = QMember("reportedMember")

// View는 QueryDSL Projections.constructor용 data class
// computed property로 파생 필드 제공 (targetType, targetId 등)
```

- `PagedResult.of(items, page, size, totalElements)` 사용
- count 쿼리 분리: `select(entity.id.count()).from(...).fetchOne()`
- page/size 유효성: `require(page >= 0)`, `require(size in 1..100)`

## Soft Delete 패턴

```kotlin
@Column(name = "deleted", nullable = false)
var deleted: Boolean = false

fun softDelete() {
    require(!deleted) { "이미 삭제된 엔티티입니다" }
    deleted = true
}

fun isDeleted(): Boolean = deleted
```

- 물리 삭제 금지 (감사 추적, 신고 대상 보존)
- 조회 포트에서 `includeDeleted: Boolean` 파라미터로 필터 제어
- QueryDSL: `entity.deleted.isFalse` 조건 추가

## 중복 방지 검증 순서

WriteService에서 저장 전 중복 검증:
1. Application-level `existsBy...()` 체크 (빠른 실패)
2. DB-level unique constraint / partial unique index (최종 방어선)

두 레이어 모두 필요. Application-level만으로는 멀티 인스턴스 환경에서 race condition 발생 가능.
