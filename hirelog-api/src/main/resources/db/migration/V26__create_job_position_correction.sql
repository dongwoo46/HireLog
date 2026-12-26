SET LOCAL lock_timeout = '5s';

-- 사람이 고친 직무의 이력. 덮어쓰지 않고 행을 더해 직무 분류 학습의 정답으로 씀
CREATE TABLE job_position_correction
(
    id               BIGSERIAL PRIMARY KEY,
    job_summary_id   BIGINT    NOT NULL REFERENCES job_summary (id),
    from_position_id BIGINT    NOT NULL REFERENCES position (id),
    to_position_id   BIGINT    NOT NULL REFERENCES position (id),
    corrected_by     BIGINT    NOT NULL REFERENCES member (id),
    created_at       TIMESTAMP NOT NULL,
    CONSTRAINT ck_job_position_correction_changed CHECK (from_position_id <> to_position_id)
);

CREATE INDEX idx_job_position_correction_job_summary_id ON job_position_correction (job_summary_id);
CREATE INDEX idx_job_position_correction_from_position_id ON job_position_correction (from_position_id);
CREATE INDEX idx_job_position_correction_to_position_id ON job_position_correction (to_position_id);
CREATE INDEX idx_job_position_correction_corrected_by ON job_position_correction (corrected_by);
