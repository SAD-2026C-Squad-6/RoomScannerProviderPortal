-- A guest's stay, paid on the Customer Portal before it arrives here. Its price is copied from the quote.
CREATE TABLE booking (
    booking_id         UUID          PRIMARY KEY,
    provider_id        UUID          NOT NULL,
    room_id            UUID          NOT NULL REFERENCES room (room_id),
    branch_id          UUID          NOT NULL,
    quote_id           UUID          NOT NULL REFERENCES quote (quote_id),
    check_in           DATE          NOT NULL,
    check_out          DATE          NOT NULL,   -- the morning the guest leaves
    room_quantity      INTEGER       NOT NULL,
    adults             INTEGER       NOT NULL,
    children           INTEGER       NOT NULL,
    premium            BOOLEAN       NOT NULL,
    nightly_rate       BIGINT        NOT NULL,   -- all amounts are in cents
    package_id         UUID,                     -- NULL = no discount
    package_name       VARCHAR(60),
    discount_amount    BIGINT        NOT NULL,
    total_amount       BIGINT        NOT NULL,
    currency           CHAR(3)       NOT NULL,
    guest_id           VARCHAR(128)  NOT NULL,   -- the Customer Portal's ID of the guest
    guest_name         VARCHAR(255)  NOT NULL,
    payment_reference  VARCHAR(255)  NOT NULL,   -- the guest's payment on the Customer Portal
    paid_amount        BIGINT        NOT NULL,   -- differs from the total only when the order was rejected for it
    paid_currency      VARCHAR(16)   NOT NULL,
    status             VARCHAR(32)   NOT NULL,
    reject_reason      VARCHAR(32),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT ck_booking_dates         CHECK (check_out > check_in),
    CONSTRAINT ck_booking_room_quantity CHECK (room_quantity BETWEEN 1 AND adults + children),
    CONSTRAINT ck_booking_status        CHECK (status IN ('PENDING_APPROVAL', 'CONFIRMED', 'CANCELLED', 'REJECTED')),
    CONSTRAINT ck_booking_reject_reason CHECK ((status = 'REJECTED') = (reject_reason IS NOT NULL)),
    -- One payment is one booking
    CONSTRAINT ux_booking_payment       UNIQUE (provider_id, payment_reference)
);
-- A quote is booked once; rejected orders do not use it up
CREATE UNIQUE INDEX ux_booking_quote ON booking (quote_id) WHERE status <> 'REJECTED';
CREATE INDEX ix_booking_provider_status ON booking (provider_id, status);
