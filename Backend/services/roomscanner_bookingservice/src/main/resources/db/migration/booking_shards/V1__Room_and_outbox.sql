-- Every shard has the same tables. A provider's rows are all on the shard that ShardRouter picks from the provider's ID.

-- Booking's copy of a Catalogue room, saved from room.created: what a stay costs and how many of the room exist.
CREATE TABLE room (
    room_id            UUID         PRIMARY KEY,
    provider_id        UUID         NOT NULL,
    branch_id          UUID         NOT NULL,
    time_zone          VARCHAR(64)  NOT NULL,   -- IANA time zone of the branch's city, e.g. Australia/Sydney
    nightly_rate       BIGINT       NOT NULL,   -- in cents
    currency           CHAR(3)      NOT NULL,
    base_quantity      INTEGER      NOT NULL,
    package_id         UUID,                    -- discount package, as the provider entered it; NULL = none
    status             VARCHAR(32)  NOT NULL DEFAULT 'ON_SALE',
    source_updated_at  TIMESTAMPTZ  NOT NULL,   -- when the Catalogue made the change this row comes from
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_room_nightly_rate  CHECK (nightly_rate >= 0),
    CONSTRAINT ck_room_base_quantity CHECK (base_quantity >= 1),
    CONSTRAINT ck_room_status        CHECK (status IN ('ON_SALE', 'CLOSED'))
);

-- Messages written in the same transaction as the change they tell about, sent to Kafka by the outbox relay.
CREATE TABLE outbox_event (
    event_id      UUID         PRIMARY KEY,
    sequence_no   BIGINT       GENERATED ALWAYS AS IDENTITY,   -- the order to send in
    topic         VARCHAR(128) NOT NULL,
    event_key     VARCHAR(128) NOT NULL,                       -- Kafka key, e.g. roomId
    payload       JSONB        NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ                                  -- NULL until sent
);
CREATE INDEX ix_outbox_unpublished ON outbox_event (sequence_no) WHERE published_at IS NULL;
