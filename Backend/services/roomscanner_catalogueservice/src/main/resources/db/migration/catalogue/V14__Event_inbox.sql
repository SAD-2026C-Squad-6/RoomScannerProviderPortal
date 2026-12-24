-- Favourited events from CP (US-0907, guide E1 and B5). CP may send a message again, so each one is stored first under
-- its messageId. While CP gives no ratings the row stays PROCESSING and is tried again at next_attempt_at; the count
-- is kept here, so a restart does not reset it. The answer is kept 7 days to send it again, as agreed with CP.
CREATE TABLE event_inbox (
    message_id       TEXT         PRIMARY KEY,
    correlation_id   TEXT         NOT NULL,
    data             JSONB        NOT NULL,   -- as CP sent it: the same messageId with other data is refused
    status           VARCHAR(16)  NOT NULL DEFAULT 'PROCESSING',
    attempts         INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    exhausted_at     TIMESTAMPTZ,             -- when EVENT_RETRY_EXHAUSTED was raised
    answer           JSONB,                   -- the whole message published on cp.events
    received_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_event_inbox_status CHECK (status IN ('PROCESSING', 'DONE')),
    CONSTRAINT ck_event_inbox_answer CHECK ((status = 'DONE') = (answer IS NOT NULL))
);
CREATE INDEX ix_event_inbox_waiting ON event_inbox (next_attempt_at) WHERE status = 'PROCESSING';

-- Made for this in V1, and never used
DROP TABLE processed_message;

-- Messages to CP carry a messageId in their own envelope, so the relay must not add an eventId to them
ALTER TABLE outbox_event ADD COLUMN adds_event_id BOOLEAN NOT NULL DEFAULT TRUE;
