-- Room types shared with the Customer Portal search (CP-SEARCH-S01): Bunk Bed, Single/Twin Bed, Double Bed.
ALTER TABLE room_listing ADD CONSTRAINT ck_room_listing_type CHECK (
    room_type IN ('BUNK_BED', 'SINGLE_TWIN_BED', 'DOUBLE_BED')
);
ALTER TABLE archived_room_listing ADD CONSTRAINT ck_archived_room_listing_type CHECK (
    room_type IN ('BUNK_BED', 'SINGLE_TWIN_BED', 'DOUBLE_BED')
);

-- ACTIVE rooms appear in search; INACTIVE rooms are kept but hidden from customers.
-- Deleting a room is different: it moves the room to archived_room_listing (PP-ROOM-S04).
ALTER TABLE room_listing ALTER COLUMN status SET DEFAULT 'ACTIVE';
ALTER TABLE room_listing ADD CONSTRAINT ck_room_listing_status CHECK (
    status IN ('ACTIVE', 'INACTIVE')
);

-- Only these currencies are used by the squad's countries (VN, AU) and USD for reference.
ALTER TABLE room_listing ADD CONSTRAINT ck_room_listing_currency CHECK (
    currency IN ('VND', 'AUD', 'USD')
);

CREATE INDEX ix_room_listing_package ON room_listing (package_id);
