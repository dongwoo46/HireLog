-- V25 가 만든 칸 채우기. ALTER 의 잠금을 쥔 채 채우지 않게 나눔
UPDATE job_summary s
   SET closed_date = p.closed_date
  FROM job_snapshot p
 WHERE p.id = s.job_snapshot_id
   AND p.closed_date IS NOT NULL;
