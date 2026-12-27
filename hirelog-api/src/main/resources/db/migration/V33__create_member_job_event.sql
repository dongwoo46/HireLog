SET LOCAL lock_timeout = '5s';

-- 회원에게 보인 공고와 회원의 행동. 보고도 고르지 않은 공고는 지나간 뒤에 알 수 없어 모아 둠
CREATE TABLE member_job_event
(
    id             BIGSERIAL   PRIMARY KEY,
    member_id      BIGINT      NOT NULL REFERENCES member (id),
    job_summary_id BIGINT      NOT NULL REFERENCES job_summary (id),
    kind           VARCHAR(20) NOT NULL,
    context        JSONB       NOT NULL,
    occurred_at    TIMESTAMP   NOT NULL,
    CONSTRAINT ck_member_job_event_kind
        CHECK (kind IN ('SHOWN', 'OPENED', 'SOURCE_OPENED', 'RATED', 'RATING_CLEARED'))
);

CREATE INDEX idx_member_job_event_member_occurred ON member_job_event (member_id, occurred_at);
CREATE INDEX idx_member_job_event_job_summary_id ON member_job_event (job_summary_id);
-- 보인 기록은 공고마다 하루 한 번
CREATE UNIQUE INDEX ux_member_job_event_shown_daily
    ON member_job_event (member_id, job_summary_id, (occurred_at::date)) WHERE kind = 'SHOWN';
