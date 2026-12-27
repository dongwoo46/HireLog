# 합동 리뷰 1회차: 추천 묶음 1

- 리뷰어 실행: a022d68ef77bd4f3d · a365e34be8d9ba3a6 · a7f5e4856ecb5702b · a22cce09ae2fac037(보안)
- 검토 커밋: 96301e9 (origin/develop 909d342 대비)
- 출처별 건수: 코드 13, 정합성 4, QA 15, 보안 7 = 39건. 겹친 것을 합쳐 25건
- 시험: Python 452개, API 901개(데스크탑), 웹 50개(맥북) 통과. P1 은 이 시험이 잡지 못함
- 미해결 보안 지적이 있어 고치기 전에는 커밋하거나 푸시하지 않음. 전문은 `~/.devkit/backup/HireLog-recommend-ml/bundle1`

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 추천 점수를 만들기 전에 재료를 모으고 서버 메모리와 채워진 비율을 잼 |
| 사람 요약 | 공고 벡터, 커리어 파일, 회사 값을 매시간 모아 저장함 <br> 수집기 스케줄러와 모델, API 의 새 테이블 3개와 업로드 주소, 프로필 화면, main_kafka 의 실패 처리 |
| 발견 | 25개 (막음 2, 후속 18, 사소 5) |
| 머지 판정 | 불가. P1, P2 |
| 위험(LLM) | high. 새 테이블 3개, 정기 작업 2개, 개인 벡터 저장이 함께 있고 막는 두 건이 «성공» 이나 조용함으로 보임(QA) |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| P1 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendFeatureJdbcStore.kt:48 | DA3 | 트랜잭션이 없어 저장이 커밋되지 않음. 기록은 성공 1600건, 표는 0행 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 묶음 2의 입력이 늘 비어 있음 | QA(Q1) |
| P2 | preprocess-pipeline/src/recommend/scheduler.py:69 | AE18 | 계산 프로세스가 강제 종료되거나 시간을 넘기면 장애가 남지 않음 | 🔴 | 버그·장애 | 이 변경 | 아니오 | 매시간 죽어도 알림이 없음 | 코드(C-01)+정합성(S1)+QA(Q2) |
| P3 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureScheduler.kt:34 | AE21 | 세 종류 밖의 예외나 재시작이면 «실행 중» 으로 남음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 계산이 멈춰도 모름 | 코드(C-02)+정합성(S2)+QA(Q3, Q4) |
| P4 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureService.kt:64 | FH6 | 회원 한 명이 실패하면 뒤 회원이 계산되지 않음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 실패를 회원마다 가두지 않음 | QA(Q5) |
| P5 | preprocess-pipeline/src/recommend/vector_runner.py:96 | FH6 | 공고 하나가 실패하면 더 오래된 공고가 모두 막힘 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 매시간 같은 공고에서 멈추고 번호도 안 남음 | 코드(C-03)+QA(Q6) |
| P6 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/profile/CareerProfileParser.kt:17 | label:missing-input-validation | 빠진 점수를 0으로 받고 글자 숫자, 순번 enum 도 받음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 성장 점수가 조용히 틀림 | 코드(C-08)+정합성(S3)+QA(Q7) |
| P7 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/CareerProfile.kt:88 | SC13 | 분류기 칸에 글자를 넣어도 통과 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 길이와 유한한 수인지만 봄 | 보안(S1)+QA(Q8) |
| P8 | docker/infra/postgres/postgresql.conf:48 | SC23 | 1초 넘는 저장의 값이 DB 로그 파일에 남음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 벡터와 연봉 차이가 로그에 남을 수 있음 | 보안(S2) |
| P9 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/presentation/controller/CareerProfileController.kt:28 | LA19 | 업로드 본문의 크기 상한이 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 큰 본문이 API 메모리를 채움 | 코드(C-04)+보안(S3) |
| P10 | hirelog-web/src/utils/careerProfile.ts:16 | label:missing-input-validation | 파일 칸을 확인하지 않고 서버로 보냄 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 잘못 고른 파일의 원문이 맥북 밖으로 나감 | 보안(S4) |
| P11 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendFeatureJdbcStore.kt:36 | SM7 | 탈퇴한 회원의 계산이 계속되고 파일도 남음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 파일 삭제 여부는 사람이 정함 | 코드(C-07)+QA(Q13)+보안(S5) |
| P12 | hirelog-web/src/utils/careerProfile.ts:10 | label:env-or-local-state-assumed | 2.1MB 파일이 운영 nginx 제한에 막힐 수 있음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 운영 제한을 확인하지 못함 | 코드(C-05) |
| P13 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/infra/persistence/jdbc/RecommendFeatureJdbcStore.kt:34 | LA23 | 모든 공고의 회사 원본을 한 번에 읽음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 공고가 늘수록 메모리가 커짐 | 코드(C-06) |
| P14 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyFeatureReader.kt:75 | label:failure-or-absence-reported-as-value | 종료일을 모르는 벤처 확인서를 «벤처 아님» 으로 봄 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 설계 3절은 모름으로 정함 | 정합성(S4) |
| P15 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/feature/RecommendFeatureService.kt:59 | AE21 | 바뀐 회사를 못 읽으면 이전 회사 값이 남음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 다른 회사의 연봉으로 점수를 매김 | QA(Q9) |
| P16 | hirelog-web/src/hooks/useCareerProfile.ts:34 | AE21 | 파일을 못 읽으면 안내가 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 올렸다고 오해함 | QA(Q10) |
| P17 | preprocess-pipeline/src/recommend/jd_lines.py:15 | label:doc-claim-contradicts-code | 12글자 미만 자격 요건이 버려짐 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 짧은 요건만 적은 공고는 제목으로 비교됨 | QA(Q11) |
| P18 | preprocess-pipeline/src/recommend/vector_runner.py:95 | AE21 | 계속 대상인 공고가 있으면 100번 돌고 성공으로 끝남 | 🟡 | 성능·손해 | 이 변경 | 아니오 | 상한에 닿은 것을 알리지 않음 | QA(Q12) |
| P19 | preprocess-pipeline/src/recommend/vector_repository.py:23 | label:required-state-not-designed | 모델 판을 저장하지 않음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 판을 바꾸면 비교할 수 없는 벡터가 섞임 | 코드(C-10) |
| P20 | preprocess-pipeline/src/main_kafka.py:197 | TT8 | 고친 충돌 처리의 시험과 근본 원인 문서가 없음 | 🟡 | 동작 무관 | 이 변경 | 아니오 | 같은 버그가 돌아와도 모름 | 코드(C-09, C-11) |
| P21 | preprocess-pipeline/src/main_kafka.py:112 | CS35 | 고친 함수 세 개가 40줄을 넘음 | 🟢 | 동작 무관 | 기존 | 아니오 | 긴 함수가 그대로 남음 (판정 갈림 없음, 코드 리뷰는 🟡) | 코드(C-12) |
| P22 | hirelog-web/src/components/profile/CareerProfileSection.tsx:30 | FE9 | hex 색을 직접 씀 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 이미 28개 파일이 같은 색을 씀 | 코드(C-13) |
| P23 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/application/profile/CareerProfileParser.kt:21 | SC13 | 본문이 null 이면 500 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 400 이어야 함 | QA(Q14)+보안(S6) |
| P24 | hirelog-api/src/main/kotlin/com/hirelog/api/recommend/domain/CareerProfile.kt:56 | label:doc-claim-contradicts-code | 최대 20,000줄은 닿을 수 없는 값 | 🟢 | 동작 무관 | 이 변경 | 아니오 | JSON 글자 상한에 먼저 걸림 | QA(Q15) |
| P25 | preprocess-pipeline/src/recommend/vector_runner.py:137 | label:doc-claim-contradicts-code | 공개 장애 문구에 서버 메모리 수치가 나옴 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 로그인 없이 볼 수 있음 | 보안(S7) |

<!-- devkit:reviewer-run hex:7b227374617465223a22756e7665726966696564222c22776879223a22eab3a0eba6ac20ed8c90eb8f8520ebb688eab080222c2266696c6573223a5b5d2c2272756e73223a5b5d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d6d6c2d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2239363330316539393934393734366635333066633765316437353065663862613465636235613139227d7d7d -->
