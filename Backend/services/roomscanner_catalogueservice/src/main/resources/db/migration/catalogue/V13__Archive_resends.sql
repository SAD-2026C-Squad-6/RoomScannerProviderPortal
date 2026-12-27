-- B5 archive re-requests (US-0822). A room waiting for Booking and payment's room.closed is asked again with
-- the same requestId every 5 minutes; after 3 re-requests ARCHIVE_STUCK is raised once and it is asked hourly.
-- Both times are kept in the row, so a restart neither resends early nor raises the alert twice.
ALTER TABLE room_listing ADD COLUMN archive_last_sent_at TIMESTAMPTZ;   -- when room.archive-requested last went out
ALTER TABLE room_listing ADD COLUMN archive_stuck_at TIMESTAMPTZ;       -- when ARCHIVE_STUCK was raised

UPDATE room_listing SET archive_last_sent_at = archive_requested_at WHERE status = 'ARCHIVE_PENDING';

-- The job looks only at pending rooms
CREATE INDEX ix_room_listing_archive_pending ON room_listing (archive_last_sent_at) WHERE status = 'ARCHIVE_PENDING';
