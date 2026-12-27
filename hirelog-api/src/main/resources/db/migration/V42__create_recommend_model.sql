SET LOCAL lock_timeout = '5s';

-- 학습한 모델과 검증 결과. 수집기(Python)만 씀. 새 모델이 나와도 옛 행을 지우지 않음
CREATE TABLE recommend_model
(
    id           BIGSERIAL   PRIMARY KEY,
    kind         VARCHAR(20) NOT NULL,
    status       VARCHAR(20) NOT NULL,
    -- 예측에 쓰는 계수
    parameters   JSONB       NOT NULL,
    -- 처음 보는 자료로 잰 오차와 비교 기준의 오차
    validation   JSONB       NOT NULL,
    -- 학습한 회사 수
    sample_count INT         NOT NULL,
    created_at   TIMESTAMP   NOT NULL,
    CONSTRAINT ck_recommend_model_kind CHECK (kind IN ('SALARY')),
    -- CANDIDATE 는 비교 기준보다 나쁘거나 같아 쓰지 않은 모델
    CONSTRAINT ck_recommend_model_status CHECK (status IN ('CANDIDATE', 'ACTIVE', 'RETIRED')),
    CONSTRAINT ck_recommend_model_sample_count CHECK (sample_count > 0)
);

CREATE UNIQUE INDEX ux_recommend_model_active ON recommend_model (kind) WHERE status = 'ACTIVE';
CREATE INDEX idx_recommend_model_kind_created_at ON recommend_model (kind, created_at);
