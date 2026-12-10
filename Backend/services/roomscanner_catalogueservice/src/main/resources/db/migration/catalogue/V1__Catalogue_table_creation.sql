-- Catalogue DB, from the team ERD (Catalogue and Search Service box),
-- plus the outbox and processed-message tables needed for reliable Kafka events.

-- Cities of the squad's subregion. A branch may only use a city listed here (PP-ROOM-S01).
CREATE TABLE city (
    city_id        VARCHAR(16)  PRIMARY KEY,
    name           VARCHAR(255) NOT NULL,
    country_code   CHAR(2)      NOT NULL,
    time_zone      VARCHAR(64)  NOT NULL,   -- IANA time zone, e.g. Asia/Ho_Chi_Minh

    CONSTRAINT uq_city_name_country UNIQUE (name, country_code)
);

-- Copy of the provider's public profile, kept up to date from Account Service events.
CREATE TABLE provider_summary (
    provider_id        UUID         PRIMARY KEY,
    company_name       VARCHAR(255) NOT NULL,
    provider_type      VARCHAR(32)  NOT NULL,   -- RESORT, HOTEL, MOTEL_HOSTEL, HOME_STAY
    logo_url           TEXT,
    source_updated_at  TIMESTAMPTZ  NOT NULL     -- older messages are ignored
);

CREATE TABLE branch (
    branch_id    UUID         PRIMARY KEY,
    provider_id  UUID         NOT NULL,         -- issued by the Account Service
    city_id      VARCHAR(16)  NOT NULL REFERENCES city (city_id),
    name         VARCHAR(255) NOT NULL,
    address      TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_branch_provider ON branch (provider_id);
CREATE INDEX ix_branch_city ON branch (city_id);

CREATE TABLE discount_package (
    package_id      UUID          PRIMARY KEY,
    provider_id     UUID          NOT NULL,
    name            VARCHAR(255)  NOT NULL,
    type            VARCHAR(32)   NOT NULL,     -- PERCENT or FIXED
    value           NUMERIC(12,2) NOT NULL CHECK (value > 0),
    currency        CHAR(3),                    -- only for FIXED
    version         INTEGER       NOT NULL DEFAULT 1,
    status          VARCHAR(32)   NOT NULL,     -- ACTIVE or CANCELLED
    effective_until TIMESTAMPTZ,                -- NULL while active; set on cancel

    CONSTRAINT ck_discount_currency CHECK (
        (type = 'FIXED' AND currency IS NOT NULL) OR (type = 'PERCENT' AND currency IS NULL)
    )
);
CREATE INDEX ix_discount_provider ON discount_package (provider_id);

-- Room identity outlives the active listing: archived rooms keep their id and branch.
CREATE TABLE room_identity (
    room_id    UUID PRIMARY KEY,
    branch_id  UUID NOT NULL REFERENCES branch (branch_id)
);
CREATE INDEX ix_room_identity_branch ON room_identity (branch_id);

CREATE TABLE room_listing (
    room_id        UUID         PRIMARY KEY REFERENCES room_identity (room_id),
    package_id     UUID         REFERENCES discount_package (package_id),
    name           VARCHAR(255) NOT NULL,
    room_type      VARCHAR(32)  NOT NULL,
    nightly_rate   BIGINT       NOT NULL CHECK (nightly_rate >= 0),   -- minor units (cents)
    currency       CHAR(3)      NOT NULL,
    capacity       INTEGER      NOT NULL CHECK (capacity > 0),
    base_quantity  INTEGER      NOT NULL CHECK (base_quantity >= 0),
    status         VARCHAR(32)  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- PP-ROOM-S04: deleted rooms move here and leave every active query.
CREATE TABLE archived_room_listing (
    room_id        UUID         PRIMARY KEY REFERENCES room_identity (room_id),
    package_id     UUID         REFERENCES discount_package (package_id),
    name           VARCHAR(255) NOT NULL,
    room_type      VARCHAR(32)  NOT NULL,
    nightly_rate   BIGINT       NOT NULL,
    currency       CHAR(3)      NOT NULL,
    capacity       INTEGER      NOT NULL,
    base_quantity  INTEGER      NOT NULL,
    archived_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- PP-ROOM-S06: the four fixed amenities.
CREATE TABLE room_amenity (
    room_id       UUID        NOT NULL REFERENCES room_identity (room_id),
    amenity_code  VARCHAR(32) NOT NULL,

    PRIMARY KEY (room_id, amenity_code),
    CONSTRAINT ck_amenity_code CHECK (
        amenity_code IN ('FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED')
    )
);

CREATE TABLE room_image (
    image_id      UUID        PRIMARY KEY,
    room_id       UUID        NOT NULL REFERENCES room_identity (room_id),
    image_data    BYTEA       NOT NULL,
    content_type  VARCHAR(64) NOT NULL,     -- image/jpeg or image/png
    position      INTEGER     NOT NULL
);
CREATE INDEX ix_room_image_room ON room_image (room_id);

-- Copy of Booking's availability per night, used by search.
CREATE TABLE room_availability (
    room_id             UUID        NOT NULL REFERENCES room_identity (room_id),
    stay_date           DATE        NOT NULL,
    quantity_available  INTEGER     NOT NULL CHECK (quantity_available >= 0),
    source_updated_at   TIMESTAMPTZ NOT NULL,

    PRIMARY KEY (room_id, stay_date)
);

-- Events written in the same transaction as the change, published by the outbox relay (CAT-18).
CREATE TABLE outbox_event (
    event_id      UUID         PRIMARY KEY,
    topic         VARCHAR(128) NOT NULL,
    event_key     VARCHAR(128) NOT NULL,   -- Kafka key, e.g. roomId
    payload       JSONB        NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ             -- NULL until sent
);
CREATE INDEX ix_outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;

-- Kafka message ids already handled, so a repeated message changes nothing.
CREATE TABLE processed_message (
    message_id    VARCHAR(128) PRIMARY KEY,
    processed_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
