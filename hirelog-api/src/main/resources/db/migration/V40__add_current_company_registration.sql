SET LOCAL lock_timeout = '5s';

-- 공고가 없어 아직 모으지 않은 지금 회사. company_profile 은 수집기만 만들어 원티드 회사 번호로만 가리킴
ALTER TABLE member_job_preference
    ADD COLUMN current_company_external_id   VARCHAR(20),
    -- 이름이 바뀐 회사의 옛 이름. 정부 자료에는 옛 이름이 남아 있음
    ADD COLUMN current_company_former_name   VARCHAR(100),
    -- 이보다 먼저 «확인 못 함» 으로 끝난 정부 출처를 다시 찾는 기준
    ADD COLUMN current_company_registered_at TIMESTAMP,
    ADD COLUMN current_tech_practices        JSONB NOT NULL DEFAULT '[]',
    ADD CONSTRAINT ck_member_job_preference_company
        CHECK (current_company_profile_id IS NULL OR current_company_external_id IS NULL),
    ADD CONSTRAINT ck_member_job_preference_external_id
        CHECK (current_company_external_id ~ '^[1-9][0-9]*$');
