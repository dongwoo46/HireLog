SET LOCAL lock_timeout = '5s';

-- 별점에서 배운 취향(TASTE)은 회원마다 하나. 연봉(SALARY) 모델은 모든 회원이 함께 써 비움
ALTER TABLE recommend_model
    ADD COLUMN member_id BIGINT REFERENCES member (id),
    DROP CONSTRAINT ck_recommend_model_kind,
    ADD CONSTRAINT ck_recommend_model_kind CHECK (kind IN ('SALARY', 'TASTE')),
    ADD CONSTRAINT ck_recommend_model_member CHECK ((kind = 'TASTE') = (member_id IS NOT NULL)),
    -- 매긴 평점을 모두 지우면 0
    DROP CONSTRAINT ck_recommend_model_sample_count,
    ADD CONSTRAINT ck_recommend_model_sample_count CHECK (sample_count >= 0);

DROP INDEX ux_recommend_model_active;
CREATE UNIQUE INDEX ux_recommend_model_active
    ON recommend_model (kind, member_id) NULLS NOT DISTINCT WHERE status = 'ACTIVE';
CREATE INDEX idx_recommend_model_member_created_at
    ON recommend_model (member_id, created_at) WHERE member_id IS NOT NULL;
