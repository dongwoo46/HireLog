-- 마감 여부. 마감일이 지난 공고는 조회할 때 판정하고, 여기엔 일찍 마감된 것이 확인된 공고만 CLOSED 로 남김
ALTER TABLE job_summary
    ADD COLUMN closed_date    DATE,
    ADD COLUMN posting_status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    ADD COLUMN closed_at      TIMESTAMP,
    ADD CONSTRAINT ck_job_summary_posting_status CHECK (posting_status IN ('OPEN', 'CLOSED')),
    ADD CONSTRAINT ck_job_summary_closed_at CHECK ((posting_status = 'CLOSED') = (closed_at IS NOT NULL));

UPDATE job_summary s
   SET closed_date = p.closed_date
  FROM job_snapshot p
 WHERE p.id = s.job_snapshot_id
   AND p.closed_date IS NOT NULL;
