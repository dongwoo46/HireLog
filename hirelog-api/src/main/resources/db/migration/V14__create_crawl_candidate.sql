-- crawl_candidate (크롤링 공고 URL 후보)
-- Python 수집기가 INSERT, Spring 스케줄러가 읽어 intake 로 투입한다.
-- created_at/updated_at 기본값: Python INSERT 가 Hibernate 를 거치지 않기 때문.
CREATE TABLE crawl_candidate
(
    id            BIGSERIAL     PRIMARY KEY,
    url           VARCHAR(1000) NOT NULL,
    platform      VARCHAR(30)   NOT NULL,
    brand_name    VARCHAR(100)  NOT NULL,
    position_name VARCHAR(255)  NOT NULL,
    status        VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    attempt_count INT           NOT NULL DEFAULT 0,
    last_error    VARCHAR(500),
    created_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_crawl_candidate_url UNIQUE (url),
    CONSTRAINT ck_crawl_candidate_status CHECK (status IN ('PENDING', 'SUBMITTED', 'DUPLICATE', 'FAILED'))
);

CREATE INDEX idx_crawl_candidate_status_id ON crawl_candidate (status, id);
