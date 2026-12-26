-- 상세가 404·410 으로 응답한 횟수. 시간 초과 같은 다른 실패와 섞어 세면 한 번의 404 로 공고를 포기함
ALTER TABLE crawl_candidate ADD COLUMN gone_count INT NOT NULL DEFAULT 0;
