ALTER TABLE accounts
    ADD COLUMN pms_starts_at    TIMESTAMPTZ,
    ADD COLUMN pms_ends_at      TIMESTAMPTZ,
    -- Payments already counted, so the same Stripe message never adds a second year
    ADD COLUMN pms_checkout_ids TEXT[] NOT NULL DEFAULT '{}';
