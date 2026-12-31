ALTER TABLE room
    ADD COLUMN closed_at TIMESTAMPTZ;   -- when it was taken off sale for good; NULL while it is on sale

ALTER TABLE booking
    ADD COLUMN cancelled_by  VARCHAR(32),    -- NULL unless it is cancelled
    ADD COLUMN cancel_reason VARCHAR(500),   -- as the receptionist reads it; NULL when none was given
    ADD CONSTRAINT ck_booking_cancelled_by CHECK (cancelled_by IN ('CUSTOMER', 'PROVIDER', 'SYSTEM'));
