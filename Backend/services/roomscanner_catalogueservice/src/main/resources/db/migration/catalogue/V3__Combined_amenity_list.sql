-- One fixed amenity list for rooms and search filters, combining:
--   PP-ROOM-S06 (room amenities): FREE_WIFI, KITCHEN, WASHING_MACHINE, PETS_ALLOWED
--   PP-SEARCH-S01 / CP-SEARCH-S02 (service filters): FREE_WIFI, PRIVATE_BATHROOM,
--     AIR_CONDITIONING, DISABLED_FACILITIES (Facilities for Disabled Guests)
ALTER TABLE room_amenity DROP CONSTRAINT ck_amenity_code;

ALTER TABLE room_amenity ADD CONSTRAINT ck_amenity_code CHECK (
    amenity_code IN (
        'FREE_WIFI',
        'KITCHEN',
        'WASHING_MACHINE',
        'PETS_ALLOWED',
        'PRIVATE_BATHROOM',
        'AIR_CONDITIONING',
        'DISABLED_FACILITIES'
    )
);
