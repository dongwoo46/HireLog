SET LOCAL lock_timeout = '5s';

-- 맥북에서 올린 커리어 기록 원문. 이름과 본문은 AES-256-GCM, 해시는 HMAC
CREATE TABLE career_document
(
    member_id      BIGINT      NOT NULL REFERENCES member (id),
    kind           VARCHAR(30) NOT NULL,
    name_hash      CHAR(64)    NOT NULL,
    name_cipher    BYTEA       NOT NULL,
    content_cipher BYTEA       NOT NULL,
    content_hash   CHAR(64)    NOT NULL,
    -- 암호화 키를 바꾼 뒤 옛 키 행을 가려 지움
    key_id         CHAR(16)    NOT NULL,
    updated_at     TIMESTAMP   NOT NULL,
    PRIMARY KEY (member_id, kind, name_hash),
    CONSTRAINT ck_career_document_kind CHECK (kind IN ('CAREER_LOG', 'INTEREST_POSTING', 'TOPIC_GAP', 'PROBLEM'))
);
