SET LOCAL lock_timeout = '5s';

-- 예상 별점을 모르는 정도(별 개수로 본 표준편차). 배운 적이 없으면 비움
ALTER TABLE recommend_prediction ADD COLUMN uncertainty REAL;
