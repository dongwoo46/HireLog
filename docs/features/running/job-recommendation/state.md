# job-recommendation 상태

## 2. Roadmap

설계서 «만드는 순서» 6단계.

| Step | Title | Status | File | Note |
|---|---|---|---|---|
| 1 | 새 공고 판별, 상세 수집, 1차 필터, 본문 저장, 기술 추출, LLM 투입 중단 | in progress | design.md | PR, 머지, 배포 남음 |
| 2 | 직무 분류, 전체 공고 화면, 주 1회 마감·변경 확인 | todo | design.md |  |
| 3 | 커리어 프로필, 초기 점수, 나를 위한 공고 화면, 평점, 모델·예측 기록, 알림 | todo | design.md |  |
| 4 | 머신러닝: 내 규칙, 닮은 공고, 취향 학습, 매일 검증 | todo | design.md |  |
| 5 | 딥러닝: 공고 문장과 직무 분류 학습, 평점 100건부터 취향 학습 비교 | todo | design.md |  |
| 6 | 지원 결과 기반 합격 가능성 | todo | design.md |  |

## 지금

- 단계: 1단계(수집, 필터, 저장, 장애 기록, MCP 공개) 개발, 3회차 재확인까지 끝
- 리뷰: 1회차 `review/panel.md`, 2회차 `review/rereview-1.md`, 3회차 `review/rereview-2.md`(새 막음 0). 3회차 뒤 고침은 독립 리뷰 없이 시험으로 확인(사용자 결정). R7은 사용자가 받아들임
- 시험: `review/test-evidence.md`. 근본 원인은 `root-cause.md`, `public-fetch.root-cause.md`, `mcp-content-type.root-cause.md`, `mcp-limits.root-cause.md`, `list-load.root-cause.md`, `browser-deadline.root-cause.md`, `body-size-guard.root-cause.md`, `message-size.root-cause.md`
- 남음: PR. 머지와 배포는 따로 확인
- 넘긴 후속: C6, C8, P6, P10, Q10, C9 일부, P9 일부, S3, S5, T6~T9, T11~T15, T17, T21~T23
- 2단계 이후: 전체 공고 화면, 프로필과 추천 화면과 평점, 취향 학습, 딥러닝, 합격 가능성
