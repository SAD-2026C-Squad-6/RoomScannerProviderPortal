-- Back to the four amenities PP-ROOM-S06 names. V3 had added three from the search examples (PP-SEARCH-S01,
-- CP-SEARCH-S02), but those are only examples of "at least 4 values", and the API contract lists four.
DELETE FROM room_amenity WHERE amenity_code NOT IN ('FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED');

ALTER TABLE room_amenity DROP CONSTRAINT ck_amenity_code;
ALTER TABLE room_amenity ADD CONSTRAINT ck_amenity_code CHECK (
    amenity_code IN ('FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED')
);
