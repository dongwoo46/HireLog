SET LOCAL lock_timeout = '5s';

-- 수집한 회사(company_profile)에 매긴 관심 단계. 옛 company 를 가리키는 member_company 와 다름
CREATE TABLE member_company_interest
(
    id                 BIGSERIAL   PRIMARY KEY,
    member_id          BIGINT      NOT NULL REFERENCES member (id),
    company_profile_id BIGINT      NOT NULL REFERENCES company_profile (id),
    level              VARCHAR(20) NOT NULL,
    created_at         TIMESTAMP   NOT NULL,
    updated_at         TIMESTAMP   NOT NULL,
    CONSTRAINT ux_member_company_interest_member_company UNIQUE (member_id, company_profile_id),
    CONSTRAINT ck_member_company_interest_level CHECK (level IN ('TOP', 'INTERESTED', 'WATCHING', 'EXCLUDED'))
);

CREATE INDEX idx_member_company_interest_company_profile_id ON member_company_interest (company_profile_id);
