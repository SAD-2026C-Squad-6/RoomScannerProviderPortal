-- PP-BOOK-S02: a paid request waiting for the receptionist never expires. Requests the old expiry job declined
-- automatically (status EXPIRED, which no longer exists) become declined requests, marked as declined by the
-- Provider Portal itself, with a reason saying why. Sold-out and off-sale declines are marked the same way from now on.
ALTER TABLE booking ADD COLUMN declined_automatically boolean NOT NULL DEFAULT false;

UPDATE booking
SET status = 'DECLINED',
    declined_automatically = true,
    decline_reason = COALESCE(decline_reason, 'Declined automatically: nobody answered before check-in (old expiry rule).')
WHERE status = 'EXPIRED';
