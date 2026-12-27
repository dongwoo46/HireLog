# 재리뷰 4회: 추천 화면과 «지금 계산»

- 검토 커밋: def2cdf (c3ff475 이후 수정)
- 리뷰어 실행: acc6923a86b83602e

## 1. 앞 지적 판정

| 지난 ID | 판정 | 근거 |
|---|---|---|
| N3 | 고침 | scheduler.py 가 켜질 때 report_interrupted() 로 남은 RUNNING 을 닫고 장애를 올림. 정상으로 도는 기록을 닫는 경로는 없음(수집기 한 대, 컨테이너 이름 고정) |

## 2. 발견 (findings)

| ID | file:line | 근거 조항 | 무엇이 틀렸나 | 등급 | 영향 | 출처 | 회귀 | 까닭 | 출처 에이전트 |
|---|---|---|---|---|---|---|---|---|---|
| N4 | preprocess-pipeline/src/recommend/scheduler.py:192 | label:failure-or-absence-reported-as-value | 켜지는 순간 DB 오류가 나면 남은 기록 닫기와 장애 올리기를 다시 하지 않음. 닫기와 장애 저장이 다른 트랜잭션 | 🟡 | 성능·손해 | 이번 수정 | 아니오 | 꺼짐과 DB 오류가 겹칠 때만 알림 한 번이 빠지고 로그는 남음 | 정합성 |
| N5 | preprocess-pipeline/src/recommend/scheduler.py:194 | label:error-swallowed-silently | DB 설정이 틀리면 read_dsn() 의 ValueError 를 잡지 않아 스케줄러가 시작하다 종료됨 | 🟢 | 동작 무관 | 이번 수정 | 예 | 설정이 틀리면 전에도 계산은 못 했음 | 정합성 |
| N6 | preprocess-pipeline/tests/recommend_tests/test_recommend_scheduler.py:177 | label:done-claimed-without-evidence | 켜질 때 report_interrupted() 를 부르는지 보는 시험이 없음 | 🟢 | 동작 무관 | 이번 수정 | 아니오 | 호출 줄이 지워져도 시험이 통과함 | 정합성 |

## 3. 처리

N5, N6 은 사용자 결정(2026-12-28)으로 같은 PR 에서 고침. N4 는 후속.

<!-- devkit:reviewer-run hex:7b227374617465223a226f6b222c2272756e73223a5b226163633639323361383662383336303265225d7d -->
<!-- devkit:standard-list hex:7b22636861696e223a22646f63732f66656174757265732f72756e6e696e672f6a6f622d7265636f6d6d656e646174696f6e2f7265766965772f7265636f6d6d656e642d766965772d70616e656c2e6d64222c22726f756e6473223a7b2231223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2263316365636265323332356663313734626266373835376265333738666538333361643066343838227d2c2232223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2263316365636265323332356663313734626266373835376265333738666538333361643066343838227d2c2235223a7b226361757365223a22505220eab8b0eca48020ebb88ceb9e9cecb998eba5bc20eca095ed9598eca78020ebaabbed95a8287472756e6b20ed8c90eca09520ebb688eab08029222c2268656164223a2264656632636466343336616332613135623463323636383263373636623233373038353838623065227d7d7d -->
