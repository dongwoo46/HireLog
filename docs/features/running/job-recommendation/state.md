# job-recommendation 상태

## 2. Roadmap

설계서 «만드는 순서» 6단계.

| Step | Title | Status | File | Note |
|---|---|---|---|---|
| 1 | 새 공고 판별, 상세 수집, 1차 필터, 본문 저장, 기술 추출, LLM 투입 중단 | done | design.md | develop 에 머지 |
| 2 | 직무 분류, 전체 공고 화면, 주 1회 마감·변경 확인 | done | job-category.md | develop 에 머지 |
| 3 | 커리어 프로필, 초기 점수, 나를 위한 공고 화면, 평점, 모델·예측 기록, 알림 | in progress | job-rating-card.md, company-info.md | 평점, 저장 4단계, 카드와 필터 개발 끝. 초기 점수, 모델, 알림 남음 |
| 4 | 머신러닝: 카테고리 순위 12개, 연봉 모델, 취향 학습, 알림 | in progress | ml-recommendation.md | 묶음 1(벡터, 커리어 파일, 추천 재료) 개발 |
| 5 | 딥러닝: 공고 문장과 직무 분류 학습, 평점 100건부터 취향 학습 비교 | todo | ml-recommendation.md |  |
| 6 | 지원 결과 기반 합격 가능성 | todo | design.md |  |

## 지금

- 단계: 3단계 중 평점, 저장 4단계(최고 관심, 관심, 지켜보기, 제외), 카드와 필터, 직군(개발, 기획) 필터, 이어서 평가하기, 내 기준 개발 끝
- 브랜치: session/job-rating-card. 설계는 `job-rating-card.md`
- 회사 정보(`company-info.md`)는 다른 세션이 나란히 진행. 금융위(PR #113), OpenDART(PR #114), 벤처기업명단(PR #115) 머지됨
- 합동 리뷰 4회차까지 끝. 기록은 `review/job-rating-card-panel.md`, `review/job-rating-card-rereview-1.md`~`3.md`
- PR #117 머지, 운영 배포 끝(2026-12-27)
- 배포 뒤 확인(2026-12-27): 도메인 규칙 대조와 수정(`job-rating-card.md` 3절). 공고가 있는 회사 160곳 중 한 줄 소개 152곳
- 배포 순서: 수집기가 V31 의 테이블을 읽으므로 API 먼저

## 1단계 기록

- 1단계(수집, 필터, 저장, 장애 기록, MCP 공개) 개발, 3회차 재확인까지 끝
- 리뷰: 1회차 `review/panel.md`, 2회차 `review/rereview-1.md`, 3회차 `review/rereview-2.md`(새 막음 0). 3회차 뒤 고침은 독립 리뷰 없이 시험으로 확인(사용자 결정). R7은 사용자가 받아들임
- 시험: `review/test-evidence.md`. 근본 원인은 `root-cause.md`, `public-fetch.root-cause.md`, `mcp-content-type.root-cause.md`, `mcp-limits.root-cause.md`, `list-load.root-cause.md`, `browser-deadline.root-cause.md`, `body-size-guard.root-cause.md`, `message-size.root-cause.md`
- 남음: PR. 머지와 배포는 따로 확인
- 넘긴 후속: C6, C8, P6, P10, Q10, C9 일부, P9 일부, S3, S5, T6~T9, T11~T15, T17, T21~T23
- 2단계 이후: 전체 공고 화면, 프로필과 추천 화면과 평점, 취향 학습, 딥러닝, 합격 가능성
