# State — company-add-search

## 0. Metadata

| Field | Value |
|---|---|
| Feature | company-add-search |
| Based on | progress.md (development-plan.md 없음) |
| Updated | 2026-12-31 |
| Overall status | in progress |

## 1. Current position

step-2 끝남. 재리뷰 4회차 판정 «머지 가능»(head 26b31ff2). step-3 의 PR 올리기가 남음. 후속: C-13(지금 회사 화면), C-17(다른 사유로 버린 사업장), C-06·C-08·C-14·C-15.

리뷰·QA 보류: develop 을 합친 뒤의 코드는 다시 리뷰하지 않음(사용자 선택). 합쳐진 코드는 각자의 PR 로 머지된 것이고, 직접 고친 것은 웹 시험 import 2줄.

## 2. Roadmap

step 수 사유: 구현은 끝났고 남은 일이 리뷰 지적 수정과 배포 뒤 화면 확인뿐

| Step | Title | Status | File | Note |
|---|---|---|---|---|
| 1 | 회사 추가, 회사·채용공고 OpenSearch 검색 구현 | done |  |  |
| 2 | 리뷰·QA 지적 수정과 재리뷰 | done |  | review/ |
| 3 | PR, 배포 뒤 화면 확인(완료 기준 1·2) | todo |  | 화면 확인은 사용자 |

## 3. Change history

| Date | Change | Reason |
|---|---|---|
| 2026-12-30 | 원티드 주소 필수 조건 폐기 | 사용자 결정: 한 소스만 있어도 등록 |

## 4. Blockers

| Issue | Step | Decision or person needed |
|---|---|---|
