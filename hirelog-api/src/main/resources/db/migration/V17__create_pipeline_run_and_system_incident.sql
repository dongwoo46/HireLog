-- 실행 기록. 수집뿐 아니라 이후 모델 학습 결과와 검증 점수도 metrics 에 저장
CREATE TABLE pipeline_run
(
    id          BIGSERIAL   PRIMARY KEY,
    job_name    VARCHAR(50) NOT NULL,
    status      VARCHAR(20) NOT NULL,
    started_at  TIMESTAMP   NOT NULL,
    finished_at TIMESTAMP,
    metrics     JSONB       NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT ck_pipeline_run_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'BLOCKED'))
);

CREATE INDEX idx_pipeline_run_job_started ON pipeline_run (job_name, started_at DESC);

-- 장애 기록. Python 수집기와 Spring 이 함께 씀. 시각은 양쪽 모두 timezone('Asia/Seoul', now())
CREATE TABLE system_incident
(
    id                BIGSERIAL    PRIMARY KEY,
    source            VARCHAR(50)  NOT NULL,
    type              VARCHAR(50)  NOT NULL,
    message           VARCHAR(500) NOT NULL,
    detail            JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status            VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    occurrence_count  INT          NOT NULL DEFAULT 1,
    first_occurred_at TIMESTAMP    NOT NULL,
    last_occurred_at  TIMESTAMP    NOT NULL,
    notified_at       TIMESTAMP,
    resolved_at       TIMESTAMP,
    resolution        VARCHAR(20),
    CONSTRAINT ck_system_incident_status CHECK (status IN ('OPEN', 'RESOLVED')),
    CONSTRAINT ck_system_incident_resolution CHECK (
        (status = 'OPEN' AND resolution IS NULL AND resolved_at IS NULL)
        OR (status = 'RESOLVED' AND resolution IN ('AUTO', 'MANUAL') AND resolved_at IS NOT NULL)
    )
);

-- 같은 장애가 이어지면 새 행 대신 횟수만 증가. 알림도 장애당 한 번
CREATE UNIQUE INDEX uk_system_incident_open ON system_incident (source, type) WHERE status = 'OPEN';
CREATE INDEX idx_system_incident_last_occurred ON system_incident (last_occurred_at DESC);
