-- 출처와 공고 ID. 수집한 공고만 채우고 기존 행과 사용자 등록 공고는 NULL
ALTER TABLE job_snapshot
    ADD COLUMN platform    VARCHAR(30),
    ADD COLUMN external_id VARCHAR(100);

CREATE UNIQUE INDEX uk_job_snapshot_platform_external_id
    ON job_snapshot (platform, external_id)
    WHERE external_id IS NOT NULL;
