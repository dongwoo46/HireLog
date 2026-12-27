SET LOCAL lock_timeout = '5s';

-- 관심 공고에 나온 기술 이름과 공고 수. 기술 사전에 있는 이름만
ALTER TABLE member_career_profile ADD COLUMN interest_skills JSONB NOT NULL DEFAULT '[]';
