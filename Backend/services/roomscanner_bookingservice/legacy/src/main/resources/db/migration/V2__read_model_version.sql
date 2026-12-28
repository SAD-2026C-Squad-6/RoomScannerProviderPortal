-- Booking's Redis read model (price:v1, avail:v1). A change that affects a room's price or free rooms raises
-- read_model_version in its own transaction; ReadModelWriter publishes rooms whose published_version is behind.
ALTER TABLE sellable_room ADD COLUMN read_model_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE sellable_room ADD COLUMN published_version BIGINT NOT NULL DEFAULT 0;
CREATE INDEX sellable_room_read_model_behind ON sellable_room (room_id) WHERE read_model_version > published_version;
