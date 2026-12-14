-- Premium discount packages (PP-DISCOUNT-S01, S02).
--   PERCENT: value is a percentage off the nightly rate, above 0 and at most 100 (two decimals allowed).
--   FIXED:   value is an amount off each night in the currency's minor units (cents; whole dong for VND),
--            like room_listing.nightly_rate, so it must be a whole number.
-- A package is never edited; cancelling sets status CANCELLED and effective_until.
ALTER TABLE discount_package ADD CONSTRAINT ck_discount_type CHECK (type IN ('PERCENT', 'FIXED'));
ALTER TABLE discount_package ADD CONSTRAINT ck_discount_status CHECK (status IN ('ACTIVE', 'CANCELLED'));
ALTER TABLE discount_package ADD CONSTRAINT ck_discount_percent_max CHECK (type <> 'PERCENT' OR value <= 100);
ALTER TABLE discount_package ADD CONSTRAINT ck_discount_fixed_whole CHECK (type <> 'FIXED' OR value = trunc(value));
ALTER TABLE discount_package ADD CONSTRAINT ck_discount_currency_code CHECK (currency IS NULL OR currency IN ('VND', 'AUD', 'USD'));
ALTER TABLE discount_package ADD CONSTRAINT ck_discount_cancel_date CHECK (
    (status = 'ACTIVE' AND effective_until IS NULL) OR (status = 'CANCELLED' AND effective_until IS NOT NULL)
);

ALTER TABLE discount_package ALTER COLUMN status SET DEFAULT 'ACTIVE';
ALTER TABLE discount_package ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now();
