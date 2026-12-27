SET LOCAL lock_timeout = '5s';

-- 공고의 업무와 자격 요건을 한 줄씩 바꾼 벡터. 수집기(Python)만 씀
-- 검색 색인의 벡터와 모델이 달라 서로 비교할 수 없음
CREATE TABLE job_text_vector
(
    job_summary_id BIGINT       NOT NULL REFERENCES job_summary (id),
    model          VARCHAR(100) NOT NULL,
    section        VARCHAR(20)  NOT NULL,
    line_no        SMALLINT     NOT NULL,
    embedding      REAL[]       NOT NULL,
    -- 글이 바뀐 공고를 다시 계산하는 기준
    text_hash      CHAR(32)     NOT NULL,
    created_at     TIMESTAMP    NOT NULL,
    CONSTRAINT pk_job_text_vector PRIMARY KEY (job_summary_id, model, section, line_no),
    CONSTRAINT ck_job_text_vector_section CHECK (section IN ('RESPONSIBILITY', 'REQUIREMENT')),
    CONSTRAINT ck_job_text_vector_line_no CHECK (line_no >= 0),
    CONSTRAINT ck_job_text_vector_embedding CHECK (cardinality(embedding) > 0)
);
