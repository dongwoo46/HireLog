# 합동 리뷰 1회차: 추천 묶음 2

- 검토 커밋: 073ba21..7340acb (origin/develop d514da2 대비)
- 보안 지적은 모두 고친 뒤에 이 기록을 올림

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 평점 없이도 공고를 나에게 맞는 순서로 보임 |
| 발견 | 25개 (🔴 6 · 🟡 15 · 🟢 4). 겹친 것을 합침 |
| 머지 판정 | 불가. P1~P6 |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| P1 | preprocess-pipeline/src/recommend/start_score.py:309 | label:spec-mismatch | 연봉이 지금 회사보다 높은지 알 수 없음 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 설계 3절의 비교가 근거에 없음 | 정합성(1) |
| P2 | preprocess-pipeline/src/recommend/posting_text.py:23 | label:spec-mismatch | 수상 문구를 읽지 않고 «1위를 향해» 를 수상으로 읽음 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 화면 문구는 «수상이나 1위 이력» | 정합성(2)+QA(9) |
| P3 | hirelog-web/src/components/JobSummaryCard.tsx:80 | label:spec-mismatch | 점수가 없는 공고에 «계산 전» 이 없음 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 추천이 말없이 빠져 보임 | 정합성(3) |
| P4 | hirelog-web/src/components/jobs/RankingNotice.tsx:11 | label:spec-mismatch | 계산 시각이 안 보임 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 계산이 며칠 멈춰도 모름 | 정합성(4) |
| P5 | hirelog-web/src/hooks/useRecommendWeights.ts:5 | SC13 | 같은 탭에서 회원이 바뀌면 앞 사람의 비중과 추천이 보임 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 캐시 열쇠에 회원이 없고 비우지 않음 | 코드(1) |
| P6 | hirelog-web/src/hooks/useRecommendWeights.ts:19 | label:failure-or-absence-reported-as-value | 비중을 저장해도 앞서 연 상세가 옛 값 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 닫힌 화면은 invalidate 로 다시 읽지 않음 | 코드(2) |
| P7 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/query/SearchCursor.kt:48 | SC23 | 커서의 비중과 점수가 API 로그에 남음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 주소와 오류 로그에 원문이 실림 | 코드(3) |
| P8 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobSummaryReadService.kt:52 | DA3 | 목록마다 활성 공고 전체의 근거를 읽음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 보이는 것은 12건뿐 | 코드(4) |
| P9 | preprocess-pipeline/src/recommend/salary_model.py:117 | label:failure-or-absence-reported-as-value | 연봉을 아는 회사가 하나 늘면 검증 묶음이 모두 섞임 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 예상 범위가 움직여 새 행이 쌓임 | 코드(5) |
| P10 | hirelog-api/src/main/resources/db/migration/V41__add_interest_skills_to_member_career_profile.sql:1 | label:deploy-order | V40 보다 먼저 배포하면 나중에 온 V40 이 거부됨 | 🟡 | 성능·손해 | 이 변경 | 아니오 | V40 이 다른 가지에 있음 | 코드(6)+QA |
| P11 | preprocess-pipeline/src/recommend/score_repository.py:129 | AE18 | 메모리를 확인하지 않고 모든 벡터를 두 벌 올림 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 공고가 늘면 서버 메모리가 모자람 | 코드(7) |
| P12 | preprocess-pipeline/src/recommend/line_match.py:19 | label:failure-or-absence-reported-as-value | 깨진 벡터 하나가 모든 공고의 성장과 방향성을 지움 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 성공으로 기록돼 알 수 없음 | QA(1) |
| P13 | preprocess-pipeline/src/recommend/score_runner.py:99 | FH6 | 연봉 학습이 실패하면 모든 회원의 점수가 멈춤 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 음수 연봉 하나로 재현 | QA(2) |
| P14 | preprocess-pipeline/src/recommend/salary_model.py:132 | label:missing-input-validation | 거의 같은 값의 칸에서 예상이 0원이 되거나 터짐 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 표준편차가 0에 가까움 | QA(3) |
| P15 | preprocess-pipeline/src/recommend/posting_text.py:83 | label:missing-input-validation | 긴 숫자 하나가 회원 전체 계산을 막음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | OverflowError | QA(4) |
| P16 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/RecommendationBoard.kt:98 | label:failure-or-absence-reported-as-value | 점수가 하나도 없는 공고가 강추 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 모르는 값을 가운데로 침 | QA(5) |
| P17 | preprocess-pipeline/src/recommend/score_repository.py:220 | DA3 | 동시에 학습하면 한쪽이 실패 | 🟡 | 성능·손해 | 이 변경 | 아니오 | UniqueViolation | QA(6) |
| P18 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/RecommendWeights.kt:9 | label:missing-input-validation | 비중에 null 이면 500 | 🟡 | 성능·손해 | 이 변경 | 아니오 | Map 안의 null 을 거르지 않음 | 코드(8)+QA(7) |
| P19 | preprocess-pipeline/src/recommend/posting_text.py:9 | label:missing-input-validation | 직원 수, 돈을 이용자 수로 읽고 근무 방식과 직급도 오독 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 실제 공고 3건 | QA(8, 9) |
| P20 | preprocess-pipeline/src/recommend/readiness.py:40 | label:spec-mismatch | 허용한 1년 부족도 모자란 것으로 보임 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 설계의 «2년 넘게» 도 «2년 이상» 이 맞음 | 정합성(9) |
| P21 | hirelog-api/src/test/kotlin/com/hirelog/api/recommend/domain/RecommendationBoardTest.kt:95 | TT8 | 기획의 강추와 MCP 차단을 확인하는 시험이 없음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 설계 13절의 시험 | 정합성(5, 12) |
| P22 | hirelog-web/src/hooks/useJobSearch.ts:122 | label:failure-or-absence-reported-as-value | 새 순위로 다시 읽는 사이 온 옛 쪽이 붙음 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 틈은 좁음 | 코드(11) |
| P23 | preprocess-pipeline/src/recommend/start_score.py:301 | label:failure-or-absence-reported-as-value | 공고에만 적힌 도메인이 «알 수 없음», 0 이하 회사 값이 근거에 보임 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 비교에 쓴 값과 근거가 다름 | 코드(10)+QA(12) |
| P24 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/query/SearchCursor.kt:54 | label:missing-input-validation | 먼 미래의 커서가 DB 오류로 처리됨 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 시각의 범위를 보지 않음 | 코드(9)+QA(11) |
| P25 | docs/features/running/job-recommendation/ml-recommendation.md:1 | label:doc-claim-contradicts-code | 승인 뒤 바뀐 것이 문서에 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 바뀐 내용까지 승인된 것으로 읽힘 | 정합성(6~8, 10, 11) |

## 3. 범위 밖 (안 본 것)

- 실제 회사 값으로 한 연봉 학습, 실제 검색을 붙인 추천순, 운영 nginx 설정

## 4. 처리

P8 의 오래된 행 정리와 P10(배포 순서)을 뺀 나머지를 고침. 판정은 `recommend-ml2-rereview-1.md`
