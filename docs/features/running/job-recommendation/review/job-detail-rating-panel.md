# 합동 리뷰 1회차: 공고 상세 비교, 평가 개편, 우리 회사 등록

- 리뷰어 실행: a08f1927a1544031c · aed3fa9b00470a8c7 · a0b7da0a9b4de9a58
- 보안 담당 실행: a670334011ee0dfa2
- 검토 커밋: 664a7ee (origin/develop 대비)
- 출처별 건수: 코드 11, 정합성 9, QA 15, 보안 4 = 39건. 겹친 것을 합쳐 24건

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 공고를 읽은 자리에서 지금 회사와 견주고 바로 평가함 |
| 사람 요약 | 우리 회사를 원티드 주소나 국민연금 검색으로 등록해 공고 회사와 비교 <br> API, V40 마이그레이션, 수집기 대상과 대조, 웹 상세·평가·마이페이지, API 배포 설정 |
| 위험(LLM) | high. 공용 조회 한도를 쓰는 새 API, 운영 표 변경, 수집 대상 SQL, 배포 비밀값 전달 |

## 2. 발견

| ID | file:line | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 근거 조항 | 출처 에이전트 | 까닭 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| P-01 | preprocess-pipeline/src/crawl/nps_lookup.py:62 | 다시 읽을 때 다른 지점의 값이 섞임 | 🔴 | 버그·장애 | 이 변경 | 아니오 | label:failure-or-absence-reported-as-value | QA Q1 | 고침 |
| P-02 | preprocess-pipeline/src/crawl/nps_lookup.py:80 | 번호와 주소가 같은 사업장이 둘이면 빈 값을 «모음»으로 저장 | 🔴 | 버그·장애 | 이 변경 | 아니오 | label:failure-or-absence-reported-as-value | 코드 C-04+QA Q2 | 고침 |
| P-03 | preprocess-pipeline/src/crawl/nps_lookup.py:36 | 고른 이름을 고쳐서 찾아 못 찾거나 흔한 이름이 됨. 괄호로 호출이 늘어남 | 🔴 | 버그·장애 | 이 변경 | 아니오 | label:output-format-assumption-wrong | QA Q3·Q4+보안 S4 | 고침 |
| P-04 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/persistence/jdbc/CompanyInfoJdbcQuery.kt:35 | 국민연금으로 고른 회사를 번호로 남이 열어 지금 회사를 추론 | 🔴 | 버그·장애 | 이 변경 | 아니오 | label:security-boundary | 보안 S1 | 고침 |
| P-05 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/PensionWorkplaceSearchService.kt:39 | 검색 제한이 회원별이 아니고 하루 한도를 넘길 수 있음 | 🔴 | 성능·손해 | 이 변경 | 아니오 | LA20 | 코드 C-03+QA Q15+보안 S3 | 고침 |
| P-06 | hirelog-web/src/components/jobs/rating/DetailRatingPanel.tsx:22 | 별점 저장 실패 뒤 같은 별을 눌러도 저장 안 됨. 저장 중에도 눌림 | 🔴 | 버그·장애 | 이 변경 | 아니오 | label:failure-or-absence-reported-as-value | 코드 C-01+QA Q10·Q11 | 고침 |
| P-07 | hirelog-web/src/components/jobs/rating/InterestLevels.tsx:8 | 평가 창을 다시 열면 관심이 저장 전으로 보임 | 🔴 | 버그·장애 | 이 변경 | 아니오 | FE13 | 코드 C-02+QA Q12 | 고침 |
| P-08 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobComparisonService.kt:63 | 다 «확인 못 함»이어도 «모으는 중» | 🔴 | 성능·손해 | 이 변경 | 아니오 | label:failure-or-absence-reported-as-value | 코드 C-05+정합성 S3·S4+QA Q5 | 고침 |
| P-09 | hirelog-web/src/components/jobs/rating/DetailRatingPanel.tsx:77 | 비교 버튼이 칸을 스크롤하면 사라짐 | 🔴 | 성능·손해 | 이 변경 | 아니오 | label:doc-claim-contradicts-code | 정합성 S1 | 고침 |
| P-10 | hirelog-web/src/components/profile/CurrentCompanyStatus.tsx:57 | «확인 못 함»의 이유를 안 보임 | 🔴 | 성능·손해 | 이 변경 | 아니오 | label:required-state-not-designed | 정합성 S2+QA Q13 | 고침 |
| P-11 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/PracticeFinder.kt:24 | «광고 트래픽», «캐시백»이 걸림 | 🔴 | 성능·손해 | 이 변경 | 아니오 | label:trigger-classifier-misfire | 정합성 S5 | 고침 |
| P-12 | hirelog-api/src/main/kotlin/com/hirelog/api/relation/infra/persistence/jdbc/JobPreferenceJdbcStore.kt:139 | 등록 시각이 서버 시간대라 다시 찾기가 안 될 수 있음 | 🔴 | 버그·장애 | 이 변경 | 아니오 | label:time-basis | QA Q6 | 고침 |
| P-13 | hirelog-api/src/main/kotlin/com/hirelog/api/company/application/CompanyComparisonReader.kt:43 | 고른 사업장의 위치가 빔 | 🟡 | 성능·손해 | 이 변경 | 아니오 | label:required-state-not-designed | 정합성 S6+QA Q9 | 국민연금으로 등록한 회원의 비교표에 위치가 늘 비어 있음 |
| P-14 | hirelog-web/src/types/comparison.ts:64 | 주석이 실제와 다름 | 🟢 | 동작 무관 | 이 변경 | 아니오 | CS29 | 코드 C-11 | 다음 수정자가 원티드 값이 늘 있다고 오해 |
| P-15 | preprocess-pipeline/src/crawl/gov_repository.py:50 | 아무 회원이 적은 옛 이름이 공유 회사의 조회에 쓰이고, 여럿이면 하나만 씀 | 🟡 | 성능·손해 | 이 변경 | 아니오 | label:data-lost-in-migration-or-rewrite | 코드 C-10+보안 S2+QA Q7·Q8 | 한 회원이 틀리게 적으면 공유 회사에 다른 회사 값이 저장될 수 있음 |
| P-16 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/external/nps/NpsWorkplaceClient.kt:51 | 쪽을 이어 부르는 전체 기한이 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | LA11 | 코드 C-06 | 공공 조회가 느리면 요청 하나가 약 50초 묶임 |
| P-17 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobComparisonService.kt:59 | 우리 회사를 두 번 조회 | 🟡 | 동작 무관 | 이 변경 | 아니오 | CS34 | 코드 C-07 | 창을 열 때마다 같은 조회가 한 번 더 돔 |
| P-18 | hirelog-api/src/main/kotlin/com/hirelog/api/company/infra/external/nps/NpsWorkplaceClient.kt:135 | 실패 한 번이 로그 두 줄 | 🟡 | 동작 무관 | 이 변경 | 아니오 | AE11 | 코드 C-08 | 실패 한 번이 로그 두 줄로 보임 |
| P-19 | hirelog-api/src/main/kotlin/com/hirelog/api/job/application/summary/JobComparisonService.kt:96 | 분석한 공고의 요약 문장을 공고 원문처럼 인용 | 🟡 | 성능·손해 | 이 변경 | 아니오 | label:doc-claim-contradicts-code | 코드 C-09 | 바꿔 쓴 문장이 공고에 적힌 말로 보임 |
| P-20 | hirelog-web/src/utils/comparison.ts:75 | 비교표 몇 줄에 출처가 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | label:required-state-not-designed | 정합성 S7 | 출처가 다른 두 값을 같은 기준으로 읽음 |
| P-21 | hirelog-web/src/components/profile/PensionWorkplaces.tsx:49 | 국민연금·모은 회사 등록에는 옛 이름 칸이 없음 | 🟡 | 성능·손해 | 이 변경 | 아니오 | label:required-state-not-designed | 정합성 S8+QA Q14 | 이름이 바뀐 회사는 벤처·금융위에서 못 찾음 |
| P-22 | docs/features/running/job-recommendation/job-detail-rating.md:1 | 회사 목록에 나온다는 문장이 국민연금 등록과 다름 | 🟢 | 동작 무관 | 이 변경 | 아니오 | label:doc-claim-contradicts-code | 정합성 S9 | 설계서를 읽는 사람이 목록에 나온다고 오해 |

## 3. 처리

- 고침(커밋 900aead): P-01~P-14, P-22
- 후속: P-15~P-21. P-15 는 공유 자료에 영향이 있어 사용자에게 알림
- 검증: 수집 429, API 1018, 웹 61 통과(데스크탑, 2026-12-27). 상세·평가 화면 360·768·1024·1280px 가로 넘침 0, 비교 버튼 고정 확인

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226130386631393237613135343430333163222c226165643366613962303034373061386337222c226130623764613061396234646539613538225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061303866313932376131353434303331633a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061656433666139623030343730613863373a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429222c22eba6acebb7b0ec96b420ec8ba4ed96892061306237646130613962346465396135383a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d64657461696c2d726174696e672d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2230363839363439343336333737346261373762353766393632383865343938336263356136316466227d7d7d -->
