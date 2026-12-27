SET LOCAL lock_timeout = '5s';

-- 추천 점수의 재료가 되는 회사 값과 비교값. 카드와 같은 코드로 Spring 이 계산하고 수집기(Python)가 읽음
CREATE TABLE recommend_feature
(
    member_id      BIGINT    NOT NULL REFERENCES member (id),
    job_summary_id BIGINT    NOT NULL REFERENCES job_summary (id),
    features       JSONB     NOT NULL,
    -- 값이 마지막으로 바뀐 시각. 마지막 계산은 pipeline_run 에 있음
    computed_at    TIMESTAMP NOT NULL,
    CONSTRAINT pk_recommend_feature PRIMARY KEY (member_id, job_summary_id)
);

CREATE INDEX idx_recommend_feature_job_summary_id ON recommend_feature (job_summary_id);
