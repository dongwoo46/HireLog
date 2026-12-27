SET LOCAL lock_timeout = '5s';

-- 회원이 공고에 매긴 평점. 추천 학습의 정답. 기준은 설계 문서 job-rating-card.md 3절
ALTER TABLE member_job_summary
    ADD COLUMN fit_rating     SMALLINT,
    ADD COLUMN aspect_ratings JSONB,
    ADD COLUMN fit_reasons    JSONB,
    ADD COLUMN apply_intent   VARCHAR(20),
    ADD COLUMN fit_note       VARCHAR(1000),
    ADD COLUMN rating_source  VARCHAR(20),
    ADD COLUMN rated_at       TIMESTAMP,
    ADD CONSTRAINT ck_member_job_summary_fit_rating CHECK (fit_rating BETWEEN 1 AND 5),
    ADD CONSTRAINT ck_member_job_summary_apply_intent CHECK (apply_intent IN ('APPLY_NOW', 'CONSIDER', 'NO')),
    ADD CONSTRAINT ck_member_job_summary_rating_source CHECK (rating_source IN ('DIRECT', 'FIRST_ROUND')),
    -- 총점, 방식, 시각은 함께 있거나 함께 없음
    ADD CONSTRAINT ck_member_job_summary_rating_complete
        CHECK (num_nonnulls(fit_rating, rating_source, rated_at) IN (0, 3));
