SET LOCAL lock_timeout = '5s';

-- 맥북 동기화가 마지막으로 끝까지 된 시각. 올릴 것이 없다고 답한 때 갱신
CREATE TABLE career_sync_state
(
    member_id BIGINT    NOT NULL PRIMARY KEY REFERENCES member (id),
    synced_at TIMESTAMP NOT NULL
);
