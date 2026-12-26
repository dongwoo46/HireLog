-- crawl_candidate 에 원티드 상세 원본과 1차 필터 결과 추가
-- 기존 행은 source_lists 가 NULL 로 남아 상세 수집 대상이 되지 않는다
-- 배열인 이유: 한 공고가 여러 직무 목록에 나옴. 하나만 적으면 작은 목록의 기준선 기록이 사라짐
ALTER TABLE crawl_candidate
    ADD COLUMN source_lists      TEXT[],
    ADD COLUMN detail            JSONB,
    ADD COLUMN detail_fetched_at TIMESTAMP,
    ADD COLUMN filter_reason     VARCHAR(50);

-- BASELINE: 목록 첫 수집 때 이미 있던 공고 · EXCLUDED: 1차 필터 제외
ALTER TABLE crawl_candidate DROP CONSTRAINT ck_crawl_candidate_status;
ALTER TABLE crawl_candidate
    ADD CONSTRAINT ck_crawl_candidate_status
        CHECK (status IN ('PENDING', 'SUBMITTED', 'DUPLICATE', 'FAILED', 'BASELINE', 'EXCLUDED'));
