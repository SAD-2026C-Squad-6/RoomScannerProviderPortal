-- Prices and free rooms are copied to Redis, where the Catalogue reads them. Every change of what a room costs or has
-- free raises its read_model_version in the same transaction, and a job then copies the rooms whose published_version
-- is behind. Triggers raise it, so no code that changes a room, a night or a package can forget to.
ALTER TABLE room
    ADD COLUMN read_model_version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN published_version  BIGINT NOT NULL DEFAULT 0;   -- the version that is in Redis

CREATE INDEX ix_room_unpublished ON room (room_id) WHERE published_version < read_model_version;

CREATE FUNCTION raise_version_of_room() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.read_model_version := OLD.read_model_version + 1;
    RETURN NEW;
END
$$;

CREATE TRIGGER tr_room_changed
    BEFORE UPDATE OF nightly_rate, currency, base_quantity, package_id, status ON room
    FOR EACH ROW EXECUTE FUNCTION raise_version_of_room();

-- Once per statement, so a long stay raises it once and not once for every night
CREATE FUNCTION raise_version_of_rooms_with_changed_nights() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE room SET read_model_version = read_model_version + 1 WHERE room_id IN (SELECT room_id FROM changed_night);
    RETURN NULL;
END
$$;

CREATE TRIGGER tr_room_night_added
    AFTER INSERT ON room_night REFERENCING NEW TABLE AS changed_night
    FOR EACH STATEMENT EXECUTE FUNCTION raise_version_of_rooms_with_changed_nights();

CREATE TRIGGER tr_room_night_changed
    AFTER UPDATE ON room_night REFERENCING NEW TABLE AS changed_night
    FOR EACH STATEMENT EXECUTE FUNCTION raise_version_of_rooms_with_changed_nights();

-- Cancelling a package also takes it off its rooms, which tr_room_changed notices
CREATE FUNCTION raise_version_of_rooms_with_package() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE room SET read_model_version = read_model_version + 1
    WHERE provider_id = NEW.provider_id AND package_id = NEW.package_id;
    RETURN NULL;
END
$$;

CREATE TRIGGER tr_discount_package_changed
    AFTER UPDATE OF name, percent_off ON discount_package
    FOR EACH ROW EXECUTE FUNCTION raise_version_of_rooms_with_package();
