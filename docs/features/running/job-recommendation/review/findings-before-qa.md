# 1단계 리뷰 지적과 처리 (QA 전)

> 처리 칸은 QA 전 기록입니다. 지금 상태는 `panel.md`를 보세요. V1~V5와 P11은 모두 고쳤습니다.

- 리뷰 대상: 4bae2c4, 비교 기준 origin/main (2026-12-26)
- 끝난 리뷰: 보안 a14a63ae8e6afe8f0, 코드 a4db11d8d67171def, 정합성 ab338f2bcc58abcd7
- 빠진 리뷰: QA. 맥 부하 때문에 시작하지 못함. 합친 표 `panel.md`는 QA 뒤에 작성
- ID의 앞 글자: V 보안, C 코드, P 정합성

## 막는 지적

| ID | 자리 | 무엇이 틀렸나 | 처리 |
|---|---|---|---|
| V1 | `preprocess-pipeline/src/url/fetcher.py`, `playwright_fetcher.py` | 누구나 등록하는 URL로 내부 주소를 읽을 수 있음 | 고침 39ed30b |
| C1, P2 | `preprocess-pipeline/src/crawl/detail_runner.py` | 공고 한 건의 예상 밖 값이 수집 회차 전체를 멈춤 | 고침 ccd1b0d |
| C2 | `hirelog-api` `LlmInvocationService.kt`, `PreLlmProcessor.kt` | 호출자가 없는 LLM 서비스, 읽는 곳이 없는 조회 2번 | 남김. 사용자 결정 «삭제 안 함»(2026-12-26) |
| C3 | `hirelog-web` `AdminJobSummaryRequestPage.tsx`, `adminService.ts` | 열 수 없는 화면과 그 화면만 쓰는 함수 | 남김. 사용자 결정 «삭제 안 함»(2026-12-26) |

## 후속과 사소

| ID | 자리 | 무엇이 틀렸나 | 처리 |
|---|---|---|---|
| P1 | `candidate_repository.py` | 읽기에 3번 실패한 공고를 영영 버림 | 고침 ccd1b0d |
| P9 | `wanted_collector.py` | 대기 중 온 차단을 다음 페이지를 연 뒤에 확인 | 고침 ccd1b0d. 마지막 공고 뒤에 온 차단은 아직 기록 안 됨 |
| C9 | `wanted_collector.py` | 주석의 컬럼 이름 틀림 | 컬럼 이름만 고침 ccd1b0d. 종결어미 주석 2줄 남음 |
| C7 | `hirelog-mcp/src/server.ts` | 오류 응답에 내부 주소와 본문이 나감 | 고침 6d6edbf |
| P5 | `CrawlCandidateSubmitService.kt` | 재게시 판정에 제목을 포함해 설계와 다름 | 코드 유지, 설계서를 고침 6d6edbf. 사용자 결정 «새 공고로 저장»(2026-12-26) |
| C4, P3 | `JobSummaryAdminService.kt` | 관리자 등록 API 3개가 Gemini를 부름 | 남김. 사용자 결정 «삭제 안 함», 설계서에 기록 |
| P4 | `WantedPostingMapper.kt`, `JobSummaryDetailView.kt` | 혜택·복지 본문이 상세 화면과 MCP에 안 나옴 | 열림 |
| C5, P7 | `IncidentScheduler.kt` | 수집 기록이 한 번도 없으면 알리지 않음 | 열림 |
| P8 | V15~V17 | `job_snapshot`의 플랫폼·공고 ID·UNIQUE와 확인·변경 시각 컬럼 없음. 주 1회 재확인도 담당 단계 없음 | 열림 |
| P6 | `tech_stack.py` | 사전에 없는 기술을 후보로 모으지 않음 | 열림 |
| P11 | `CrawlCandidateSubmitScheduler.kt`, `CrawlCandidateSubmitService.kt` | 예외 메시지 원문을 `last_error`와 장애 상세에 저장 | 열림 |
| P10 | `JdIntakePolicy.kt` | `core_text`에 소개와 혜택이 빠져 설계와 다름 | 열림 |
| C6 | `StuckProcessingRecoveryScheduler.kt` | 200자 넘는 제목은 복구 경로에서 저장 실패 | 열림 |
| C8 | `IncidentJpaAdapter.kt` | 쓰기·조회 포트를 한 클래스가 구현하고 엔티티를 반환 | 열림 |
| V2 | `hirelog-mcp/src/server.ts` | 외부인이 쓴 공고 본문을 외부 자료 표시 없이 AI에 전달 | 열림 |
| V3 | `http.ts`, `fetcher.py` | 등록 하루 상한, 응답 크기·전체 시간 상한 없음 | 열림 |
| V4 | `JobSummaryTextReq.kt` | 직접 입력 본문의 길이 상한 없음 | 열림 |
| V5 | `rateLimit.ts`, `http.ts` | 호출 제한 설정값이 잘못되면 제한이 꺼짐 | 열림 |
