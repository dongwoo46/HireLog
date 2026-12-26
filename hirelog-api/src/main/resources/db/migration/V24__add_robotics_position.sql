-- 분류 규칙이 고르는 «Robotics Engineer». 없으면 로봇 공고 저장이 실패함
INSERT INTO position (name, normalized_name, status, category_id, created_at, updated_at)
SELECT 'Robotics Engineer', 'robotics_engineer', 'ACTIVE', c.id, now(), now()
  FROM position_category c
 WHERE c.normalized_name = 'it_software'
   AND NOT EXISTS (SELECT 1 FROM position p WHERE p.normalized_name = 'robotics_engineer');
