SET LOCAL lock_timeout = '5s';

-- 공고를 비교할 내 기준. member 는 로그인마다 읽는 테이블이라 나눔
CREATE TABLE member_job_preference
(
    member_id                  BIGINT    PRIMARY KEY REFERENCES member (id),
    skills                     JSONB     NOT NULL,
    wanted_domains             JSONB     NOT NULL,
    avoided_domains            JSONB     NOT NULL,
    current_company_profile_id BIGINT    REFERENCES company_profile (id),
    base_salary                BIGINT,
    created_at                 TIMESTAMP NOT NULL,
    updated_at                 TIMESTAMP NOT NULL,
    CONSTRAINT ck_member_job_preference_base_salary CHECK (base_salary > 0)
);

CREATE INDEX idx_member_job_preference_current_company ON member_job_preference (current_company_profile_id);
