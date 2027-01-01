-- Money that goes back to a guest: always the whole payment, as a new Stripe transfer. A row is saved together with the
-- change that ends the booking or refuses the order, and a job then sends it.
CREATE TABLE return_payout (
    booking_id      UUID          PRIMARY KEY REFERENCES booking (booking_id),   -- a payment goes back once at most
    status          VARCHAR(32)   NOT NULL DEFAULT 'PENDING',
    payout_ref      VARCHAR(255),                -- Stripe's transfer (tr_...)
    failure_reason  TEXT,                        -- why Stripe refused it
    first_tried_at  TIMESTAMPTZ,                 -- NULL = Stripe was not asked yet
    next_try_at     TIMESTAMPTZ,                 -- NULL = settled
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT ck_return_payout_status    CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_return_payout_ref       CHECK ((status = 'SUCCEEDED') = (payout_ref IS NOT NULL)),
    CONSTRAINT ck_return_payout_failure   CHECK ((status = 'FAILED') = (failure_reason IS NOT NULL)),
    CONSTRAINT ck_return_payout_next_try  CHECK ((status = 'PENDING') = (next_try_at IS NOT NULL))
);
CREATE INDEX ix_return_payout_due ON return_payout (next_try_at) WHERE next_try_at IS NOT NULL;
