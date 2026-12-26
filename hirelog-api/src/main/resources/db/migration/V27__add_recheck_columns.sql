SET LOCAL lock_timeout = '5s';

-- 주 1회 재확인. 수집기가 job_snapshot 에 결과를 쓰고, API 가 apply_requested_at 을 보고 job_summary 에 반영
ALTER TABLE job_snapshot
    ADD COLUMN last_checked_at    TIMESTAMP,
    ADD COLUMN raw_hash           VARCHAR(64),
    ADD COLUMN raw_history        JSONB   NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN content_changed_at TIMESTAMP,
    ADD COLUMN check_attempted_at TIMESTAMP,
    ADD COLUMN check_failed_count INT     NOT NULL DEFAULT 0,
    ADD COLUMN check_gone_count   INT     NOT NULL DEFAULT 0,
    ADD COLUMN source_closed_at   TIMESTAMP,
    ADD COLUMN apply_requested_at TIMESTAMP;

CREATE INDEX idx_job_snapshot_apply_requested ON job_snapshot (apply_requested_at)
    WHERE apply_requested_at IS NOT NULL;

-- 화면에 표시하는 날짜. 원본이 바뀌었어도 본문이 그대로면 남기지 않음
ALTER TABLE job_summary
    ADD COLUMN content_changed_at TIMESTAMP;
