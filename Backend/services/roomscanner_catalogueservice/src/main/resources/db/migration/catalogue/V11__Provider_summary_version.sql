-- Provider Summary sync from the Account Service (B1, US-0818).
-- Account sends a version with each profile change; an update that is not newer than the stored one is ignored,
-- so a late or repeated message never overwrites a newer profile. 0 marks a row no message has updated yet.
ALTER TABLE provider_summary ADD COLUMN source_version BIGINT NOT NULL DEFAULT 0;

-- From now on this is when the copy here last changed, for people reading the table; the version decides.
COMMENT ON COLUMN provider_summary.source_updated_at IS 'When this copy last changed here';
COMMENT ON COLUMN provider_summary.source_version IS 'The profile version from Account; only a newer one replaces the row';
COMMENT ON COLUMN provider_summary.provider_type IS 'RESORT, HOTEL, MOTEL_HOSTEL or HOMESTAY';
