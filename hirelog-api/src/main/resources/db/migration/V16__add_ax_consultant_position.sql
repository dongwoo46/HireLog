-- 수집 직무 «AX 컨설턴트» 에 맞는 포지션. 없으면 공고가 미분류로만 저장됨
INSERT INTO position (name, normalized_name, status, category_id, created_at, updated_at)
SELECT 'AX Consultant', 'ax_consultant', 'ACTIVE', c.id, now(), now()
  FROM position_category c
 WHERE c.normalized_name = 'product_planning'
   AND NOT EXISTS (SELECT 1 FROM position p WHERE p.normalized_name = 'ax_consultant');
