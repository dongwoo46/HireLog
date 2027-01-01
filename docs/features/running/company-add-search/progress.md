# company-add-search

## 현황
- 브랜치 `feature/company-add-search` · worktree `.worktrees/company-add-search` · 상태 완료 조건 확정 전

## 완료 기준

확정: 사람 · 2026-12-30 · 조건 a5aaab99 · 효과 물음

| 조건 | 확인 방법 | 결과 | 증거 | 축 |
|---|---|---|---|---|
| 회사 목록에서 국민연금 검색으로 사업장을 고르고 원티드 주소를 넣어 추가하면 목록에 바로 보이고 다음 수집에서 5개 소스가 채워진다 | 실행 화면 확인과 수집기 시험 | 대기 |  | 화면 |
| 마이페이지는 모은 회사 검색과 지정만 된다 | 실행 화면 확인 | 대기 |  | 화면 |
| 회사 정보(이름과 모은 값)가 OpenSearch 에 색인되고 회사 목록·검색·필터가 그 색인으로 동작해 띄어쓰기 차이, (주) 표기, 일부 글자로도 찾는다 | 검색 시험 | 통과 | hirelog-api/src/test/kotlin/com/hirelog/api/company/infra/persistence/opensearch/CompanyOpenSearchAdapterTest.kt | 기타 |
| 채용공고가 OpenSearch 에 색인되고 회사명·직무명 일부 글자로도 찾으며 그 일치가 본문 일치보다 위에 온다 | 검색 시험 | 통과 | hirelog-api/src/test/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryPostingFieldsIndexTest.kt | 기타 |
| 관련 시험이 통과한다 | 데스크탑 시험 실행 | 통과 | hirelog-api/src/test/kotlin/com/hirelog/api/company/application/CompanyProfileDbTest.kt | 기타 |

효과 평가: 시험만 · 2026-12-30

## 효과 평가

시험 항목: hirelog-api/src/test/kotlin/com/hirelog/api/job/infra/persistence/opensearch/JobSummaryOpenSearchQueryTest.kt, hirelog-api/src/test/kotlin/com/hirelog/api/company/application/CompanyProfileDbTest.kt

## 목표
회사 목록에서 회사 추가, 마이페이지는 내 회사 지정만, 회사·채용공고 검색 품질 개선(OpenSearch).

## 결정 (사용자 2026-12-30)
- 추가 위치: 회사 목록. 국민연금 이름 검색으로 사업장 선택 → 그 회사를 기준으로 5개 소스(원티드·국민연금·금융위·DART·벤처) 수집
- 원티드 주소 필수 — 원티드 이름 검색은 robots.txt 차단
- 추가 즉시 목록 노출, 값은 다음 수집 회차에 채움(소스별 «수집 중»)
- 추가한 회사는 로그인 사용자 모두에게 공개 · «우리 회사»는 바꾸지 않음
- 마이페이지: 모은 회사 검색 후 지정만(등록 폼 제거)
- 검색: 사용자 화면의 회사 목록·검색·필터를 OpenSearch 로. 채용공고는 이미 OpenSearch → 품질 개선. 관리자 화면은 DB 유지
- 설정: testLayout=mirror, qaNumber=off

## 확인한 사실
- `company_profile` 은 Python 수집기가 씀 → API 이벤트 없음, 색인 동기화는 주기 작업 필요
- 수집 대상 선정: `crawl/company_repository.py` `_SELECT_TARGETS_SQL`(공고 + member_job_preference) — 추가 요청 테이블을 더해야 함
- 정부 출처 대조 기준: 원티드 또는 CHOSEN(`crawl/gov_repository.py`)
- 목록 API `/api/company-profiles` 는 CHOSEN 전용 회사를 숨김
- 채용공고 키워드 검색: `JobSummaryOpenSearchQuery.buildKeywordQuery` (multi_match best_fields, nori)
