-- Creates (branch, room, image upload) sent with an Idempotency-Key happen once (US-0815, guide risk R13).
-- The row is written in the same transaction as the create, so a key exists only if its create succeeded.
CREATE TABLE idempotency_key (
    provider_id      UUID         NOT NULL,
    idempotency_key  VARCHAR(128) NOT NULL,
    request_hash     CHAR(64)     NOT NULL,   -- SHA-256 of the operation and its body
    response         JSONB,                   -- first result; empty only inside the creating transaction
    expires_at       TIMESTAMPTZ  NOT NULL,

    PRIMARY KEY (provider_id, idempotency_key)
);
CREATE INDEX ix_idempotency_key_expiry ON idempotency_key (expires_at);
