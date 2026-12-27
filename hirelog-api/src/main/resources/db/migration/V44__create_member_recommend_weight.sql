SET LOCAL lock_timeout = '5s';

-- 회원이 정한 카테고리 비중. 행이 없으면 처음 비중을 씀
CREATE TABLE member_recommend_weight
(
    member_id  BIGINT    PRIMARY KEY REFERENCES member (id),
    weights    JSONB     NOT NULL,
    updated_at TIMESTAMP NOT NULL
);
