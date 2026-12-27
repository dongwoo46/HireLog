# hirelog-api 스키마와 마이그레이션
<!-- devkit:pointer
path: ^hirelog-api/src/main/(resources/db/migration/.*\.sql|kotlin/.*/domain/.*\.kt)$
why: Flyway 버전 규칙, nullable FK 다형성
-->
<!-- devkit:scope repo-only -->

## Flyway 마이그레이션

- 버전: `V{N}__{description}.sql`
- 개발 중 미적용 버전은 기존 파일에 append 가능
- 운영 적용 후에는 신규 버전으로 분리 (체크섬 불일치 방지)
- partial unique index는 반드시 Flyway로 관리 (JPA annotation 지원 불가)

## nullable FK 다형성 패턴 (Report)

여러 엔티티를 참조하는 신고/이력 테이블에서 `targetType + targetId` polymorphic 방식 금지.
→ nullable FK 컬럼 분리 사용.

```kotlin
val jobSummaryId: Long? = null
val boardId: Long? = null
// ...

val targetType: TargetType
    get() = when {
        jobSummaryId != null -> TargetType.JOB_SUMMARY
        boardId != null -> TargetType.BOARD
        else -> throw IllegalStateException()
    }
```

- DB FK constraint 적용 가능
- 중복 방지: PostgreSQL partial unique index 필수
- 단일 대상 강제: `listOfNotNull(...).size == 1` 검증 + DB CHECK constraint
