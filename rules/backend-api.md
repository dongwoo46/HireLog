# hirelog-api 코딩 컨벤션
<!-- devkit:pointer
path: ^hirelog-api/src/main/(kotlin/.*\.kt|resources/recommend/.*)$
why: 엔티티 설계, Command 포트 이름, Response DTO 변환
-->
<!-- devkit:scope repo-only -->

## 엔티티 설계 패턴

```kotlin
@Entity
class Foo protected constructor(   // protected constructor 필수

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    // 불변 필드: val + updatable = false
    @Column(nullable = false, updatable = false)
    val ownerId: Long,

    // 가변 필드: var
    var status: FooStatus

) : BaseEntity() {   // 또는 VersionedEntity (낙관적 락 필요 시)

    // 상태 변경은 도메인 메서드로만
    fun doSomething() {
        require(status == FooStatus.ACTIVE) { "..." }
        status = FooStatus.DONE
    }

    // 팩토리 메서드
    companion object {
        fun create(ownerId: Long, ...): Foo {
            require(ownerId > 0) { "..." }
            return Foo(ownerId = ownerId, ...)
        }
    }
}
```

### BaseEntity vs VersionedEntity

| 클래스 | 용도 | 필드 |
|---|---|---|
| `BaseEntity` | 일반 엔티티 | `createdAt`, `updatedAt` |
| `VersionedEntity` | 낙관적 락 필요 (동시 수정 가능성) | `createdAt`, `updatedAt`, `@Version` |

- `Member`, `JobSummary` → `VersionedEntity`
- `JobSummaryReview`, `Report`, `Board`, `Comment` → `BaseEntity`

---

## Command 포트 메서드 명명

```kotlin
interface FooCommand {
    fun save(foo: Foo): Foo
    fun findById(id: Long): Foo?
    fun existsBy{Condition}(...): Boolean
    fun findBy{Condition}AndStatus(...): Foo?
}
```

## Response DTO 변환

```kotlin
data class FooRes(...) {
    companion object {
        fun from(view: FooView) = FooRes(...)
    }
}
```

- View → Res 변환은 `from(view)` 팩토리 패턴
- 익명 처리: `if (view.anonymous) null else view.authorUsername`
- 삭제된 댓글 내용: `if (view.deleted) "(삭제된 댓글입니다)" else view.content`

## 2026-03-30 변경 기록

- [API 와 웹의 인증, 전형 단계 변경](../docs/reference/hirelog-api-web-update-2026-03-30-auth-and-stages.md)
- [리뷰 접근 정책](../docs/reference/hirelog-review-access-policy-2026-03-30.md)
- [웹 변경](../docs/reference/hirelog-web-update-2026-03-30.md)
