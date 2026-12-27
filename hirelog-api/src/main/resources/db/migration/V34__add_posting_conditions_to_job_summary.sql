SET LOCAL lock_timeout = '5s';

-- 공고를 거르는 조건. 모르면 비움. max_years 만 비면 상한 없음
ALTER TABLE job_summary
    ADD COLUMN min_years SMALLINT,
    ADD COLUMN max_years SMALLINT,
    ADD COLUMN location  VARCHAR(100),
    ADD COLUMN is_remote BOOLEAN,
    ADD CONSTRAINT ck_job_summary_years CHECK (min_years >= 0 AND max_years >= min_years);
