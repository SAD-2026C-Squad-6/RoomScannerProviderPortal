-- No order from the Customer Portal is connected yet, so there are no bookings that lack the new column
ALTER TABLE booking
    ADD COLUMN cp_order_id     VARCHAR(128) NOT NULL,             -- the Customer Portal's ID of the order
    ADD COLUMN outcome_version INTEGER      NOT NULL DEFAULT 1,   -- 1 when it arrives, one more with each outcome CP is told
    ADD CONSTRAINT ux_booking_cp_order UNIQUE (cp_order_id);      -- one order is one booking

-- What the Customer Portal is told about its orders. A message is sent again, unchanged, until CP confirms it.
CREATE TABLE outcome_message (
    outcome_id    VARCHAR(64)  PRIMARY KEY,         -- also the message's correlationId, which CP's answer repeats
    topic         VARCHAR(128) NOT NULL,
    cp_order_id   VARCHAR(128) NOT NULL,            -- the Kafka key
    message       TEXT         NOT NULL,            -- as it is sent every time
    times_sent    INTEGER      NOT NULL DEFAULT 0,
    next_send_at  TIMESTAMPTZ,                      -- NULL = not sent any more
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    confirmed_at  TIMESTAMPTZ,                      -- when CP confirmed it
    failure       TEXT                              -- why it stopped without that: a person has to settle it with CP
);
CREATE INDEX ix_outcome_message_due ON outcome_message (next_send_at) WHERE next_send_at IS NOT NULL;
