# 재리뷰 2회차: 공고 상세 비교, 평가 개편, 우리 회사 등록

- 리뷰어 실행: a50b74026c8ad7854

- 검토 커밋: 900aead (664a7ee 대비 · 고침 커밋 900aead)
- 앞 회차: docs/features/running/job-recommendation/review/job-detail-rating-panel.md
- 범위: 1회차 P-01~P-11 의 판정과 고침 커밋의 새 막음
- 방법: 코드 대조. 시험은 고친 쪽이 데스크탑에서 실행함(수집 429, API 1018, 웹 61 통과)

## 1. 요약

| 항목 | 값 |
|---|---|
| 의도 판정 | 명확. 1회차 지적을 고침 |
| 사람 요약 | 고른 사업장만 읽고, 국민연금으로 고른 회사는 남이 못 열며, 검색 횟수를 제한하고 화면 오류를 고침 |
| 발견 | 1개 (막음 0 · 사소 1) |
| 위험(LLM) | medium. 공용 조회 한도를 쓰는 새 API 와 수집 대상 SQL 은 남음 |

## 2. 발견 (findings)

| ID | file:line | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 근거 조항 |
|---|---|---|---|---|---|---|---|---|
| R-01 | hirelog-web/src/types/comparison.ts:42 | waiting 주석이 새 notFound 와 뜻이 겹침 | 🟢 | 동작 무관 | 이 변경 | 아니오 | 다음 수정자가 두 값을 헷갈림 | CS29 |

## 2-1. 재리뷰 — 지난 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| P-01 | 고침 | nps_lookup.py:55 다시 읽을 때도 이름, 번호, 주소가 같은 줄만 합침 |
| P-02 | 고침 | nps_lookup.py:70 한 달에 둘 이상이면 SEVERAL_MATCHED |
| P-03 | 고침 | nps_lookup.py:78 고른 이름 그대로 한 번만 조회 |
| P-04 | 고침 | CompanyProfileReadService.kt:39, 우리 회사와 관심 등록도 WANTED 만 |
| P-05 | 고침 | PensionSearchQuota.kt:27 회원 30번, 전체 300번 |
| P-06 | 고침 | DetailRatingPanel.tsx:23 실패하면 별을 되돌리고 저장 중에는 잠금 |
| P-07 | 고침 | DetailRatingPanel.tsx:29 관심 상태를 창 바깥에서 만듦 |
| P-08 | 고침 | JobComparisonService.kt:65 남은 출처가 있을 때만 «모으는 중» |
| P-09 | 고침 | DetailRatingPanel.tsx:81 비교 버튼 sticky |
| P-10 | 고침 | CurrentCompanyStatus.tsx:24 출처마다 이유 표시 |
| P-11 | 고침 | PracticeFinder.kt:24 «광고 트래픽», «캐시백» 제외 |
| P-12 | 고침 | JobPreferenceJdbcStore.kt 등록 시각을 DB 의 KST 로 저장(900aead) |
| P-13 | 고침 | CompanyComparisonReader.kt 원티드 주소가 없으면 국민연금 주소(900aead) |

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226135306237343032366338616437383534225d2c226e6f746573223a5b22eba6acebb7b0ec96b420ec8ba4ed96892061353062373430323663386164373835343a20ec9c84ec9e84ebacb8ec979020c2abeba6acebb7b020eb8c80ec8381c2bb20eb8c80ec838120ebaaa9eba19dc2b7ecbba4ebb08b20ebb294ec9c84eab08020ec9786ec96b420ec9c84ec9e84ebacb820eb8c80ec8381ec9d8020eb8c80eca1b0ed9598eca78020ebaabbed9688ec8ab5eb8b88eb8ba428ed84b420ec8381ed959ceba78c20ebb48429225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f6a6f622d64657461696c2d726174696e672d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2230363839363439343336333737346261373762353766393632383865343938336263356136316466227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2235646439306339356636333334383635363430633761323638313164663166373635633432393564227d7d7d -->
