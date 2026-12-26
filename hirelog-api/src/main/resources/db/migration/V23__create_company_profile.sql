-- 채용 사이트의 회사. 기존 company 는 이름이 유일해야 해서 동명 회사를 담지 못함
-- 공고와는 crawl_candidate.detail 의 회사 번호로 이어짐. 쓰는 쪽은 수집기(Python)뿐
CREATE TABLE company_profile
(
    id          BIGSERIAL    PRIMARY KEY,
    platform    VARCHAR(30)  NOT NULL,
    external_id VARCHAR(100) NOT NULL,
    name        VARCHAR(200) NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT timezone('Asia/Seoul', now()),
    CONSTRAINT uk_company_profile_platform_external_id UNIQUE (platform, external_id)
);

-- 출처마다 원본 한 행. 같은 항목이 여러 출처에 있어도 덮어쓰지 않음
CREATE TABLE company_source_data
(
    id                 BIGSERIAL   PRIMARY KEY,
    company_profile_id BIGINT      NOT NULL REFERENCES company_profile (id),
    source             VARCHAR(30) NOT NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    payload            JSONB,
    attempt_count      INT         NOT NULL DEFAULT 0,
    -- 404·410 횟수. 시간 초과 같은 다른 실패와 섞어 세면 한 번의 404 로 회사를 포기함
    gone_count         INT         NOT NULL DEFAULT 0,
    last_error         VARCHAR(500),
    fetched_at         TIMESTAMP,
    updated_at         TIMESTAMP   NOT NULL DEFAULT timezone('Asia/Seoul', now()),
    CONSTRAINT uk_company_source_data_profile_source UNIQUE (company_profile_id, source),
    CONSTRAINT ck_company_source_data_status CHECK (status IN ('PENDING', 'FETCHED', 'GONE')),
    CONSTRAINT ck_company_source_data_fetched CHECK (
        status <> 'FETCHED' OR (payload IS NOT NULL AND fetched_at IS NOT NULL)
    )
);
