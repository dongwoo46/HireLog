-- 성공 알림은 회차당 한 번. 배포 전 회차는 알리지 않음
ALTER TABLE pipeline_run ADD COLUMN notified_at TIMESTAMP;
UPDATE pipeline_run SET notified_at = timezone('Asia/Seoul', now()) WHERE status <> 'RUNNING';
