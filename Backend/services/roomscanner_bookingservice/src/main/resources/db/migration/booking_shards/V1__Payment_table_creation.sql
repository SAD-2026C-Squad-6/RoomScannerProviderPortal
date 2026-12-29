-- Money in: payments that the Customer Portal collected before it sent the order
CREATE TABLE payment (
    cp_order_id  UUID         PRIMARY KEY,
    provider_id  UUID         NOT NULL,
    customer_id  UUID         NOT NULL,
    -- Null when the order was refused, as no booking exists then
    booking_ref  VARCHAR(64),
    -- Stripe's payment (pi_...). One payment pays for one order only
    payment_ref  VARCHAR(128) NOT NULL,
    -- In cents
    amount       BIGINT       NOT NULL,
    currency     CHAR(3)      NOT NULL,
    paid_at      TIMESTAMPTZ  NOT NULL,
    received_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_payment_payment_ref UNIQUE (payment_ref),
    CONSTRAINT ck_payment_amount CHECK (amount > 0)
);

-- Money out: a payment that goes back to the customer in a new Stripe transfer
CREATE TABLE return_payout (
    return_payout_id UUID         PRIMARY KEY,
    cp_order_id      UUID         NOT NULL REFERENCES payment (cp_order_id),
    -- Stripe's transfer (tr_...). Null until the money was sent
    payout_ref       VARCHAR(128),
    -- In cents
    amount           BIGINT       NOT NULL,
    currency         CHAR(3)      NOT NULL,
    status           VARCHAR(32)  NOT NULL,
    failure_reason   TEXT,
    -- For the job that sends the money
    attempts         INTEGER      NOT NULL DEFAULT 0,
    next_try_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- An order's money goes back once at most
    CONSTRAINT uq_return_payout_cp_order_id UNIQUE (cp_order_id),
    CONSTRAINT ck_return_payout_amount CHECK (amount > 0),
    CONSTRAINT ck_return_payout_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    -- A transfer reference exists exactly for the returns that succeeded
    CONSTRAINT ck_return_payout_ref_by_status CHECK ((status = 'SUCCEEDED') = (payout_ref IS NOT NULL))
);

-- The job only looks for returns that still have to be sent
CREATE INDEX ix_return_payout_pending ON return_payout (next_try_at) WHERE status = 'PENDING';
