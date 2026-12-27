SET LOCAL lock_timeout = '5s';

-- 회사 번호로 공고를 찾는 조회용. 식은 CompanyInfoJdbcQuery 와 같아야 색인을 씀
CREATE INDEX idx_crawl_candidate_company
    ON crawl_candidate (platform, (detail #>> '{payload,company,company_id}'));
