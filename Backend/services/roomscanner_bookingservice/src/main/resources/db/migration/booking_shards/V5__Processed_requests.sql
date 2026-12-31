-- The Customer Portal's requests that were answered, so the same request again gets the same reply.
-- shortcut: rows are kept for good; delete old ones with a job once the table gets big.
CREATE TABLE processed_request (
    message_id    TEXT         PRIMARY KEY,
    body_hash     CHAR(64)     NOT NULL,   -- SHA-256 of the operation and data
    reply         TEXT         NOT NULL,   -- as it was sent
    processed_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
