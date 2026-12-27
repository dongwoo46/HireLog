SET LOCAL lock_timeout = '5s';

-- 맥북에서 만들어 올린 관심 공고와 커리어의 벡터. 본인 추천에만 쓰고 API 응답에 싣지 않음
CREATE TABLE member_career_profile
(
    member_id                    BIGINT       PRIMARY KEY REFERENCES member (id),
    model                        VARCHAR(100) NOT NULL,
    created_on                   DATE         NOT NULL,
    -- 384차원 float16(리틀 엔디언)을 줄마다 이어 붙인 값
    interest_work_vectors        BYTEA        NOT NULL,
    interest_requirement_vectors BYTEA        NOT NULL,
    career_vectors               BYTEA        NOT NULL,
    topics                       JSONB        NOT NULL,
    topic_classifier             JSONB        NOT NULL,
    uploaded_at                  TIMESTAMP    NOT NULL
);
