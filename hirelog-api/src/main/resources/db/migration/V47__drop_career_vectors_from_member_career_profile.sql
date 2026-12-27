SET LOCAL lock_timeout = '5s';

-- 쓰는 곳이 없음. 벡터에서도 커리어 내용이 일부 추정될 수 있어 두지 않음(사용자 결정 2026-12-27)
ALTER TABLE member_career_profile DROP COLUMN career_vectors;
