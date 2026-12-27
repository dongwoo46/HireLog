SET LOCAL lock_timeout = '5s';

-- 공고가 없어 아직 모으지 않은 지금 회사. company_profile 은 수집기만 만들어 번호로만 가리킴
-- 번호는 원티드 회사 번호 또는 국민연금에서 고른 사업장의 «사업자번호 6자리-이름과 주소의 해시»
ALTER TABLE member_job_preference
    ADD COLUMN current_company_external_id   VARCHAR(40),
    -- 국민연금에서 고른 사업장의 이름, 사업자번호 앞 6자리, 주소. 원티드로 등록하면 비어 있음
    ADD COLUMN current_company_workplace     JSONB,
    -- 이름이 바뀐 회사의 옛 이름. 정부 자료에는 옛 이름이 남아 있음
    ADD COLUMN current_company_former_name   VARCHAR(100),
    -- 이보다 먼저 «확인 못 함» 으로 끝난 정부 출처를 다시 찾는 기준
    ADD COLUMN current_company_registered_at TIMESTAMP,
    ADD COLUMN current_tech_practices        JSONB NOT NULL DEFAULT '[]',
    ADD CONSTRAINT ck_member_job_preference_company
        CHECK (current_company_profile_id IS NULL OR current_company_external_id IS NULL),
    ADD CONSTRAINT ck_member_job_preference_external_id
        CHECK (current_company_external_id ~ CASE WHEN current_company_workplace IS NULL
                                                  THEN '^[1-9][0-9]*$' ELSE '^[0-9]{6}-[0-9a-f]{16}$' END),
    ADD CONSTRAINT ck_member_job_preference_workplace
        CHECK (current_company_workplace IS NULL OR current_company_external_id IS NOT NULL);
