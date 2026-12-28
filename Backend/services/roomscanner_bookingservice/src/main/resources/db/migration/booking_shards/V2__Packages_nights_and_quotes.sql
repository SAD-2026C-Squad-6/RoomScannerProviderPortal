-- A provider's discount package. Premium guests get it on the rooms it is put on, until the provider cancels it.
CREATE TABLE discount_package (
    package_id    UUID         PRIMARY KEY,
    provider_id   UUID         NOT NULL,
    name          VARCHAR(60)  NOT NULL,
    percent_off   INTEGER      NOT NULL,
    version       INTEGER      NOT NULL DEFAULT 1,   -- goes up with every change
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    cancelled_at  TIMESTAMPTZ,                       -- NULL while it is running

    CONSTRAINT ck_discount_package_percent_off CHECK (percent_off BETWEEN 1 AND 50)
);
CREATE INDEX ix_discount_package_provider ON discount_package (provider_id);
-- Two running packages of one provider cannot have the same name
CREATE UNIQUE INDEX ux_discount_package_running_name ON discount_package (provider_id, lower(name)) WHERE cancelled_at IS NULL;

CREATE INDEX ix_room_provider ON room (provider_id);

-- How many of a room are held on a night, by bookings that are waiting or confirmed. No row = none.
CREATE TABLE room_night (
    room_id  UUID     NOT NULL REFERENCES room (room_id),
    night    DATE     NOT NULL,
    held     INTEGER  NOT NULL,

    PRIMARY KEY (room_id, night),
    CONSTRAINT ck_room_night_held CHECK (held >= 0)
);

-- A price given to a guest. It holds no rooms.
CREATE TABLE quote (
    quote_id         UUID         PRIMARY KEY,
    provider_id      UUID         NOT NULL,
    room_id          UUID         NOT NULL REFERENCES room (room_id),
    check_in         DATE         NOT NULL,
    check_out        DATE         NOT NULL,   -- the morning the guest leaves
    room_quantity    INTEGER      NOT NULL,
    adults           INTEGER      NOT NULL,
    children         INTEGER      NOT NULL,
    premium          BOOLEAN      NOT NULL,
    nightly_rate     BIGINT       NOT NULL,   -- all amounts are in cents
    package_id       UUID,                    -- NULL = no discount
    package_name     VARCHAR(60),
    discount_amount  BIGINT       NOT NULL,
    total_amount     BIGINT       NOT NULL,   -- what the guest pays, discount taken off
    currency         CHAR(3)      NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at       TIMESTAMPTZ  NOT NULL,

    CONSTRAINT ck_quote_dates         CHECK (check_out > check_in),
    CONSTRAINT ck_quote_room_quantity CHECK (room_quantity BETWEEN 1 AND adults + children)
);
