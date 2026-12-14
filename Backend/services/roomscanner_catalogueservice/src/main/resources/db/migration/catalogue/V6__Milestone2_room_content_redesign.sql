-- Milestone 2 redesign ("Catalogue and Search service: development guide", Shared ERD v7).
-- Booking and payment now owns room prices, quantity, discount packages and nightly availability
-- (its Sellable Room and Availability Read Model), so the Catalogue keeps room content only.

-- ---------- Room listing: content only, with a lifecycle ----------
ALTER TABLE room_listing DROP CONSTRAINT ck_room_listing_currency;
ALTER TABLE room_listing DROP CONSTRAINT ck_room_listing_status;
ALTER TABLE room_listing DROP CONSTRAINT ck_room_listing_type;
ALTER TABLE room_listing DROP COLUMN package_id;      -- also drops its foreign key and index
ALTER TABLE room_listing DROP COLUMN nightly_rate;
ALTER TABLE room_listing DROP COLUMN currency;
ALTER TABLE room_listing DROP COLUMN base_quantity;

-- Room type codes agreed with CP: BUNK, SINGLE_TWIN, DOUBLE
UPDATE room_listing SET room_type = CASE room_type
    WHEN 'BUNK_BED' THEN 'BUNK' WHEN 'SINGLE_TWIN_BED' THEN 'SINGLE_TWIN' WHEN 'DOUBLE_BED' THEN 'DOUBLE'
    ELSE room_type END;
ALTER TABLE room_listing ADD CONSTRAINT ck_room_listing_type CHECK (room_type IN ('BUNK', 'SINGLE_TWIN', 'DOUBLE'));

-- DRAFT until Booking and payment accepts the room (room.sellable); ARCHIVE_PENDING while it closes it
UPDATE room_listing SET status = 'DRAFT' WHERE status <> 'ACTIVE';
ALTER TABLE room_listing ALTER COLUMN status SET DEFAULT 'DRAFT';
ALTER TABLE room_listing ADD CONSTRAINT ck_room_listing_status CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVE_PENDING'));

ALTER TABLE room_listing ADD COLUMN draft_reason TEXT;                          -- why Booking refused the room
ALTER TABLE room_listing ADD COLUMN archive_request_id UUID;                    -- the open archive request
ALTER TABLE room_listing ADD COLUMN archive_requested_at TIMESTAMPTZ;
ALTER TABLE room_listing ADD COLUMN archive_attempts INTEGER NOT NULL DEFAULT 0; -- kept across restarts (B5)
ALTER TABLE room_listing ADD COLUMN version INTEGER NOT NULL DEFAULT 1;          -- optimistic edits (R7)
ALTER TABLE room_listing ADD CONSTRAINT ck_room_listing_archive_request CHECK (
    (status = 'ARCHIVE_PENDING') = (archive_request_id IS NOT NULL)
);

-- ---------- Archived listing: content only ----------
ALTER TABLE archived_room_listing DROP CONSTRAINT ck_archived_room_listing_type;
ALTER TABLE archived_room_listing DROP COLUMN package_id;
ALTER TABLE archived_room_listing DROP COLUMN nightly_rate;
ALTER TABLE archived_room_listing DROP COLUMN currency;
ALTER TABLE archived_room_listing DROP COLUMN base_quantity;
UPDATE archived_room_listing SET room_type = CASE room_type
    WHEN 'BUNK_BED' THEN 'BUNK' WHEN 'SINGLE_TWIN_BED' THEN 'SINGLE_TWIN' WHEN 'DOUBLE_BED' THEN 'DOUBLE'
    ELSE room_type END;
ALTER TABLE archived_room_listing ADD CONSTRAINT ck_archived_room_listing_type CHECK (room_type IN ('BUNK', 'SINGLE_TWIN', 'DOUBLE'));

-- ---------- Room identity: owner and creation time ----------
ALTER TABLE room_identity ADD COLUMN provider_id UUID;
UPDATE room_identity ri SET provider_id = b.provider_id FROM branch b WHERE b.branch_id = ri.branch_id;
ALTER TABLE room_identity ALTER COLUMN provider_id SET NOT NULL;
ALTER TABLE room_identity ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now();
CREATE INDEX ix_room_identity_provider ON room_identity (provider_id);

-- ---------- Branch: optimistic edits ----------
ALTER TABLE branch ADD COLUMN version INTEGER NOT NULL DEFAULT 1;

-- ---------- Room images: positions 1 to 10, unique per room ----------
-- Deferrable, so a reorder or a gap close can swap positions inside one transaction.
UPDATE room_image SET position = position + 1;
ALTER TABLE room_image ADD CONSTRAINT ck_room_image_position CHECK (position BETWEEN 1 AND 10);
ALTER TABLE room_image ADD CONSTRAINT uq_room_image_position UNIQUE (room_id, position) DEFERRABLE INITIALLY DEFERRED;

-- ---------- Now owned by Booking and payment ----------
DROP TABLE room_availability;   -- replaced by Booking's Availability Read Model (Redis, read-only here)
DROP TABLE discount_package;    -- PP-DISCOUNT-S01, S02 belong to Booking and payment
