-- Image files move out of the database into the image storage (C5, #111); a row keeps only the key of its files.
-- SQL cannot copy the old files there, so images uploaded before this change are removed. Nothing was deployed yet:
-- they were test uploads on developers' machines.
DELETE FROM room_image;
ALTER TABLE room_image DROP COLUMN image_data;
ALTER TABLE room_image ADD COLUMN storage_key VARCHAR(255) NOT NULL;
ALTER TABLE room_image ADD CONSTRAINT uq_room_image_storage_key UNIQUE (storage_key);
