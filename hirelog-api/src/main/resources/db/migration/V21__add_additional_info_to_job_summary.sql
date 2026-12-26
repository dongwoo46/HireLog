-- 정해진 구역에 들지 않는 본문(기술 스택 원문, 근무지, 고용 형태, 지원 안내 등). 이전 공고는 NULL
ALTER TABLE job_summary ADD COLUMN additional_info TEXT;
