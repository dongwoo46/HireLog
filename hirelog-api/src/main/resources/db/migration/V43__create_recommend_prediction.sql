SET LOCAL lock_timeout = '5s';

-- 공고마다 매긴 카테고리 점수. 수집기(Python)가 쓰고 Spring 이 비중을 곱해 종합을 냄. 본인에게만 응답
-- 덮어쓰지 않고 크게 바뀐 공고만 새 행을 남김. 목록을 내리는 동안 앞 시각의 순위를 다시 만들 수 있음
CREATE TABLE recommend_prediction
(
    id             BIGSERIAL   PRIMARY KEY,
    member_id      BIGINT      NOT NULL REFERENCES member (id),
    job_summary_id BIGINT      NOT NULL REFERENCES job_summary (id),
    -- 점수를 매긴 계산식. 다르면 점수를 견줄 수 없음
    scorer         VARCHAR(30) NOT NULL,
    -- 카테고리마다 직군 안의 순위(0~1). 모르는 카테고리는 없음
    scores         JSONB       NOT NULL,
    evidence       JSONB       NOT NULL,
    readiness      JSONB       NOT NULL,
    -- 한 회차의 모든 행이 같은 시각
    computed_at    TIMESTAMP   NOT NULL,
    CONSTRAINT ux_recommend_prediction_member_job_time UNIQUE (member_id, job_summary_id, computed_at)
);

CREATE INDEX idx_recommend_prediction_job_summary_id ON recommend_prediction (job_summary_id);
CREATE INDEX idx_recommend_prediction_member_computed_at ON recommend_prediction (member_id, computed_at);
