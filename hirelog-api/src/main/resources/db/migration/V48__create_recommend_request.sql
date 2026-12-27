SET LOCAL lock_timeout = '5s';

-- 회원이 누른 «지금 계산». 회원마다 마지막 요청 하나. API 가 남기고 수집기(Python)가 10초마다 읽어 계산
CREATE TABLE recommend_request
(
    member_id     BIGINT      PRIMARY KEY REFERENCES member (id),
    status        VARCHAR(20) NOT NULL,
    requested_at  TIMESTAMP   NOT NULL,
    -- 누를 때의 마지막 점수 시각. 끝난 뒤의 시각과 다르면 순위가 바뀐 것
    ranked_before TIMESTAMP,
    started_at    TIMESTAMP,
    finished_at   TIMESTAMP,
    -- 끝남을 사이트 알림으로 보낸 시각
    notified_at   TIMESTAMP,
    CONSTRAINT ck_recommend_request_status CHECK (status IN ('WAITING', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_recommend_request_finished CHECK ((status IN ('SUCCEEDED', 'FAILED')) = (finished_at IS NOT NULL))
);
