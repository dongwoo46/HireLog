# HireLog 프로젝트 개발 규칙
<!-- devkit:pointer
path: ^(hirelog-api|hirelog-web|preprocess-pipeline)/.*\.(kt|kts|py|ts|tsx)$
why: 프로젝트 구조, 데이터 흐름, hirelog-api 레이어와 포트 이름
-->
<!-- devkit:scope repo-only -->

## 프로젝트 구조

```
HireLog/
├── hirelog-api/          ← Spring Boot / Kotlin 백엔드
├── hirelog-web/          ← React / TypeScript 프론트엔드
└── preprocess-pipeline/  ← Python JD 전처리 파이프라인
```

---

## 전체 데이터 흐름

```
hirelog-web (React)
  → REST API (hirelog-api, Spring Boot)
  → Outbox → Debezium → Kafka
  → preprocess-pipeline (Python, 3개 worker: URL/TEXT/OCR)
  → Kafka response
  → hirelog-api consumer
  → LLM 요약
  → OpenSearch 인덱싱
```

# hirelog-api 아키텍처 규칙

## 헥사고날 + CQRS 레이어 구조

```
{domain}/
├── domain/
│   ├── model/          ← JPA 엔티티 (Aggregate Root)
│   └── type/           ← enum 타입
├── application/
│   ├── port/
│   │   ├── {Entity}Command.kt   ← 쓰기 포트 (인터페이스)
│   │   └── {Entity}Query.kt     ← 조회 포트 (인터페이스)
│   ├── view/           ← QueryDSL Projection DTO
│   ├── {Entity}WriteService.kt  ← Command 유스케이스
│   └── {Entity}ReadService.kt   ← Query 유스케이스
├── infrastructure/
│   ├── {Entity}JpaRepository.kt ← Spring Data JPA
│   └── adapter/
│       ├── {Entity}JpaCommandAdapter.kt  ← Command 포트 구현체
│       └── {Entity}JpaQueryAdapter.kt    ← Query 포트 구현체 (QueryDSL)
└── presentation/
    └── controller/
        ├── dto/
        │   ├── request/
        │   └── response/
        └── {Entity}Controller.kt
```

## 포트 네이밍 규칙

| 종류 | 인터페이스 | 구현체 |
|---|---|---|
| 쓰기 포트 | `{Entity}Command` | `{Entity}JpaCommandAdapter` |
| 조회 포트 | `{Entity}Query` | `{Entity}JpaQueryAdapter` |

- `Command` 포트: `save()`, `findById()`, `existsBy...()` 등 단건 CUD
- `Query` 포트: View 반환, 페이징, 집계 조회 — `PagedResult<{Entity}View>` 반환

## 패키지 예외

- `relation/domain/model/` — 연관 관계 엔티티 (Like, Follow 등) 위치
  - 포트/서비스는 주체 도메인 패키지에 위치
  - 예: `BoardLike` → `relation/domain/model/`, 포트는 `board/application/port/`
