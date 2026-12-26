SET LOCAL lock_timeout = '5s';

-- 정부 출처에서 같은 회사인지 확인하지 못한 상태. 이유는 last_error, 찾아본 시각은 fetched_at
ALTER TABLE company_source_data
    DROP CONSTRAINT ck_company_source_data_status,
    ADD CONSTRAINT ck_company_source_data_status
        CHECK (status IN ('PENDING', 'FETCHED', 'GONE', 'NO_MATCH'));
