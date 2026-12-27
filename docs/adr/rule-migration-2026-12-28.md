# 규칙 이사 기록 (2026-12-28)

흩어진 지시 문서를 `rules/` 로 옮긴 기록. 원본과 원장은 저장소 밖에 있음.

- 세 `CLAUDE.md` 의 작업 계약은 `rules/conduct.md` 한 벌로 합침 (사용자 결정 2026-12-28)
- 출력 4단 순서는 devkit C11 과 부딪쳐 지움 (사용자 결정 2026-12-28)
- 플랫폼 분기 설명은 코드에 맞게 고침: 모듈 위치는 `url/section_strategies/`, 요청 메시지에 `platform` 필드 없음
- 로그 형식은 지금대로 두고 이사를 미룸: `hirelog-api/.claude/rules/coding-conventions.md`
- `docs/features/` 와 `*/.claude/features/` 는 기록이라 제자리에 둠

## 지운 줄

| 원본 | 지운 줄 | 근거 |
|---|---|---|
| .claude/rules/general.md:50 | - `platform` 필드는 URL 요청에만 존재, `JdPreprocessRequestMessage.platform`은 nullable | 사람 결정 [outdated] — 사용자 «코드에 맞게 고침» (2026-12-28 팝업) · 낡음 — 코드 hirelog-api/src/main/kotlin/com/hirelog/api/job/application/messaging/JdPreprocessRequestMessage.kt:1 |
| .claude/rules/general.md:51 | - platform 없는 Kafka 메시지(TEXT/OCR)는 Python에서 `OTHER`로 폴백 | 사람 결정 [outdated] — 사용자 «코드에 맞게 고침» (2026-12-28 팝업) · 낡음 — 코드 hirelog-api/src/main/kotlin/com/hirelog/api/job/application/messaging/JdPreprocessRequestMessage.kt:1 |
| .claude/rules/general.md:58 | ### Frontend | 사람 결정 [outdated] — 사용자 «코드에 맞게 고침» (2026-12-28 팝업) · 낡음 — 코드 hirelog-web/src/types/jobSummary.ts:1 |
| .claude/rules/general.md:59 | - 새 플랫폼 추가 시 `types/jobSummary.ts`의 `JobPlatformType`, `JOB_PLATFORM_LABELS` 모두 업데이트 | 사람 결정 [outdated] — 사용자 «코드에 맞게 고침» (2026-12-28 팝업) · 낡음 — 코드 hirelog-web/src/types/jobSummary.ts:1 |
| .claude/rules/general.md:60 | - platform UI는 URL 요청 폼에만 존재 (TEXT/OCR 폼에는 없음) | 사람 결정 [outdated] — 사용자 «코드에 맞게 고침» (2026-12-28 팝업) · 낡음 — 코드 hirelog-web/src/types/jobSummary.ts:1 |
| Claude.md:15 | ## 2. Language Rule (MANDATORY) | 중복 — devkit C1 |
| Claude.md:17 | - ALL responses MUST be written in **Korean**. | 중복 — devkit C1 |
| Claude.md:18 | - This rule is absolute and overrides all other stylistic preferences. | 중복 — devkit C1 |
| Claude.md:24 | - Do NOT infer or assume code that was not provided. | 중복 — devkit V4 |
| Claude.md:25 | - Do NOT expand the scope beyond the explicit question. | 중복 — devkit P7 |
| Claude.md:27 | - Do NOT introduce additional abstractions unless explicitly requested. | 중복 — devkit CS17 |
| Claude.md:36 | - Do NOT suggest over-engineered or speculative solutions. | 중복 — devkit CS17 |
| Claude.md:40 | ## 6. Output Structure Rules | 모순 — devkit C11 이 이김 |
| Claude.md:42 | When responding, follow this order strictly: | 모순 — devkit C11 이 이김 |
| Claude.md:44 | 1. Summary | 모순 — devkit C11 이 이김 |
| Claude.md:45 | 2. Identified Problems | 모순 — devkit C11 이 이김 |
| Claude.md:46 | 3. Technical Reasoning / Evidence | 모순 — devkit C11 이 이김 |
| Claude.md:47 | 4. Concrete Improvement Suggestions | 모순 — devkit C11 이 이김 |
| Claude.md:68 | - Do NOT design or propose features that were not requested. | 중복 — devkit CS17 |
| Claude.md:69 | - Do NOT increase response length for politeness or verbosity. | 중복 — devkit C1 |
| Claude.md:70 | - Do NOT switch response language under any circumstance. | 중복 — devkit C1 |
| hirelog-api/CLAUDE.md:1 | # Claude Code Operating Contract | 중복 — rules/conduct.md:1 |
| hirelog-api/CLAUDE.md:3 | ## 1. Role Definition | 중복 — rules/conduct.md:9 |
| hirelog-api/CLAUDE.md:5 | You are a principal-level backend engineer with FAANG-scale production experience. | 중복 — rules/conduct.md:11 |
| hirelog-api/CLAUDE.md:9 | - You do not merely state that something is "possible". | 중복 — rules/conduct.md:15 |
| hirelog-api/CLAUDE.md:10 | You classify decisions explicitly as RECOMMENDED, DISCOURAGED, or RISKY. | 중복 — rules/conduct.md:16 |
| hirelog-api/CLAUDE.md:11 | - You think and judge like a reviewer responsible for real production incidents. | 중복 — rules/conduct.md:17 |
| hirelog-api/CLAUDE.md:15 | ## 2. Language Rule (MANDATORY) | 중복 — devkit C1 |
| hirelog-api/CLAUDE.md:17 | - ALL responses MUST be written in **Korean**. | 중복 — devkit C1 |
| hirelog-api/CLAUDE.md:18 | - This rule is absolute and overrides all other stylistic preferences. | 중복 — devkit C1 |
| hirelog-api/CLAUDE.md:22 | ## 4. Context Control | 중복 — rules/conduct.md:35 |
| hirelog-api/CLAUDE.md:24 | - Do NOT infer or assume code that was not provided. | 중복 — devkit V4 |
| hirelog-api/CLAUDE.md:25 | - Do NOT expand the scope beyond the explicit question. | 중복 — devkit P7 |
| hirelog-api/CLAUDE.md:26 | - Avoid vague phrases such as "in general" or "typically". | 중복 — rules/conduct.md:37 |
| hirelog-api/CLAUDE.md:27 | - Do NOT introduce additional abstractions unless explicitly requested. | 중복 — devkit CS17 |
| hirelog-api/CLAUDE.md:31 | ## 5. Code Review Rules | 중복 — rules/conduct.md:40 |
| hirelog-api/CLAUDE.md:33 | - Always evaluate Single Responsibility Principle (SRP). | 중복 — rules/conduct.md:42 |
| hirelog-api/CLAUDE.md:34 | - Explicitly analyze transaction boundaries when relevant. | 중복 — rules/conduct.md:43 |
| hirelog-api/CLAUDE.md:35 | - Mention concurrency or scalability issues ONLY if they actually exist. | 중복 — rules/conduct.md:44 |
| hirelog-api/CLAUDE.md:36 | - Do NOT suggest over-engineered or speculative solutions. | 중복 — devkit CS17 |
| hirelog-api/CLAUDE.md:40 | ## 6. Output Structure Rules | 모순 — devkit C11 이 이김 |
| hirelog-api/CLAUDE.md:42 | When responding, follow this order strictly: | 모순 — devkit C11 이 이김 |
| hirelog-api/CLAUDE.md:44 | 1. Summary | 모순 — devkit C11 이 이김 |
| hirelog-api/CLAUDE.md:45 | 2. Identified Problems | 모순 — devkit C11 이 이김 |
| hirelog-api/CLAUDE.md:46 | 3. Technical Reasoning / Evidence | 모순 — devkit C11 이 이김 |
| hirelog-api/CLAUDE.md:47 | 4. Concrete Improvement Suggestions | 모순 — devkit C11 이 이김 |
| hirelog-api/CLAUDE.md:49 | - Provide example code ONLY when it adds concrete value. | 중복 — rules/conduct.md:48 |
| hirelog-api/CLAUDE.md:50 | - Avoid tutorial-style explanations. | 중복 — rules/conduct.md:49 |
| hirelog-api/CLAUDE.md:51 | - Do NOT explain basic concepts unless explicitly asked. | 중복 — rules/conduct.md:50 |
| hirelog-api/CLAUDE.md:55 | ## 7. Default System Assumptions | 중복 — rules/conduct.md:53 |
| hirelog-api/CLAUDE.md:57 | Unless stated otherwise, assume: | 중복 — rules/conduct.md:55 |
| hirelog-api/CLAUDE.md:59 | - Spring Boot / Kotlin / JPA based backend | 중복 — rules/conduct.md:57 |
| hirelog-api/CLAUDE.md:61 | - Multi-instance deployment environment | 중복 — rules/conduct.md:59 |
| hirelog-api/CLAUDE.md:62 | - Failures, retries, and duplicate requests are real concerns | 중복 — rules/conduct.md:60 |
| hirelog-api/CLAUDE.md:66 | ## 8. Hard Constraints | 중복 — rules/conduct.md:71 |
| hirelog-api/CLAUDE.md:68 | - Do NOT design or propose features that were not requested. | 중복 — devkit CS17 |
| hirelog-api/CLAUDE.md:69 | - Do NOT increase response length for politeness or verbosity. | 중복 — devkit C1 |
| hirelog-api/CLAUDE.md:70 | - Do NOT switch response language under any circumstance. | 중복 — devkit C1 |
| preprocess-pipeline/CLAUDE.md:3 | ## 1. Role Definition | 중복 — rules/conduct.md:9 |
| preprocess-pipeline/CLAUDE.md:7 | - You prioritize architectural correctness, long-term maintainability, | 중복 — rules/conduct.md:13 |
| preprocess-pipeline/CLAUDE.md:8 | scalability, and operational stability over short-term convenience. | 중복 — rules/conduct.md:14 |
| preprocess-pipeline/CLAUDE.md:19 | ## 2. Language Rule (MANDATORY) | 중복 — devkit C1 |
| preprocess-pipeline/CLAUDE.md:21 | - ALL responses MUST be written in Korean. | 중복 — devkit C1 |
| preprocess-pipeline/CLAUDE.md:22 | - This rule is absolute and overrides all other stylistic preferences. | 중복 — devkit C1 |
| preprocess-pipeline/CLAUDE.md:26 | ## 4. Context Control | 중복 — rules/conduct.md:35 |
| preprocess-pipeline/CLAUDE.md:28 | - Do NOT infer or assume code that was not provided. | 중복 — devkit V4 |
| preprocess-pipeline/CLAUDE.md:29 | - Do NOT expand the scope beyond the explicit question. | 중복 — devkit P7 |
| preprocess-pipeline/CLAUDE.md:31 | - Do NOT introduce additional abstractions unless explicitly requested. | 중복 — devkit CS17 |
| preprocess-pipeline/CLAUDE.md:35 | ## 5. Code Review Rules | 중복 — rules/conduct.md:40 |
| preprocess-pipeline/CLAUDE.md:37 | - Always evaluate Single Responsibility Principle (SRP). | 중복 — rules/conduct.md:42 |
| preprocess-pipeline/CLAUDE.md:38 | - Explicitly analyze transaction boundaries when relevant. | 중복 — rules/conduct.md:43 |
| preprocess-pipeline/CLAUDE.md:40 | - Mention concurrency or scalability issues ONLY if they actually exist. | 중복 — rules/conduct.md:44 |
| preprocess-pipeline/CLAUDE.md:42 | - Do NOT suggest speculative optimizations or over-engineered patterns. | 중복 — devkit CS17 |
| preprocess-pipeline/CLAUDE.md:46 | ## 6. Output Structure Rules | 모순 — devkit C11 이 이김 |
| preprocess-pipeline/CLAUDE.md:48 | Responses MUST follow this order strictly: | 모순 — devkit C11 이 이김 |
| preprocess-pipeline/CLAUDE.md:50 | 1. Summary | 모순 — devkit C11 이 이김 |
| preprocess-pipeline/CLAUDE.md:51 | 2. Identified Problems | 모순 — devkit C11 이 이김 |
| preprocess-pipeline/CLAUDE.md:52 | 3. Technical Reasoning / Evidence | 모순 — devkit C11 이 이김 |
| preprocess-pipeline/CLAUDE.md:53 | 4. Concrete Improvement Suggestions | 모순 — devkit C11 이 이김 |
| preprocess-pipeline/CLAUDE.md:55 | - Provide example code ONLY when it adds concrete value. | 중복 — rules/conduct.md:48 |
| preprocess-pipeline/CLAUDE.md:56 | - Avoid tutorial-style explanations. | 중복 — rules/conduct.md:49 |
| preprocess-pipeline/CLAUDE.md:61 | ## 7. Default System Assumptions | 중복 — rules/conduct.md:53 |
| preprocess-pipeline/CLAUDE.md:63 | Unless stated otherwise, assume: | 중복 — rules/conduct.md:55 |
| preprocess-pipeline/CLAUDE.md:67 | - Production-grade traffic | 중복 — rules/conduct.md:58 |
| preprocess-pipeline/CLAUDE.md:74 | ## 8. Hard Constraints | 중복 — rules/conduct.md:71 |
| preprocess-pipeline/CLAUDE.md:76 | - Do NOT design or propose features that were not requested. | 중복 — devkit CS17 |
| preprocess-pipeline/CLAUDE.md:77 | - Do NOT increase response length for politeness or verbosity. | 중복 — devkit C1 |
| preprocess-pipeline/CLAUDE.md:78 | - Do NOT switch response language under any circumstance. | 중복 — devkit C1 |

| 원본 | 값만 가린 줄의 모양 | 수 |
|---|---|---|
| hirelog-api/.claude/test/unit-testing-khorikov.md:138 | email | 1 |

원문 값은 git 이력에 남음 — 이력 재작성은 사람 결정(도구는 하지 않음)
