-- Search engine (US-0901, development guide "Search"; PP-SEARCH-S01, PP-SEARCH-M01).

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- The one way text is prepared for searching: lower case, no accents, anything but letters and digits is a space.
-- "Khách sạn" becomes "khach san" and "Wi-Fi" becomes "wi fi". Typed text, provider names and search terms all
-- use it, so they can be compared directly. Vietnamese đ is a letter of its own, not a d with an accent.
CREATE FUNCTION search_text(value TEXT) RETURNS TEXT
LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
RETURN btrim(regexp_replace(
    translate(regexp_replace(normalize(lower(value), NFD), '[̀-ͯ]', '', 'g'), 'đĐ', 'dd'),
    '[^[:alnum:]]+', ' ', 'g'));

-- Kept up to date by PostgreSQL itself. The trigram index makes LIKE '%word%' fast.
ALTER TABLE provider_summary ADD COLUMN search_name TEXT GENERATED ALWAYS AS (search_text(company_name)) STORED;
CREATE INDEX ix_provider_summary_search_name ON provider_summary USING gin (search_name gin_trgm_ops);

-- Words people type and the code each one means. Adding a word, in any language, is a new row, not a code change.
CREATE TABLE search_term (
    term       VARCHAR(100) NOT NULL,
    language   CHAR(2)      NOT NULL,
    code_type  VARCHAR(16)  NOT NULL,
    code       VARCHAR(32)  NOT NULL,

    PRIMARY KEY (term, language),
    CONSTRAINT ck_search_term_text CHECK (term <> '' AND term = search_text(term)),
    CONSTRAINT ck_search_term_code CHECK (
        (code_type = 'PROVIDER_TYPE' AND code IN ('RESORT', 'HOTEL', 'MOTEL_HOSTEL', 'HOMESTAY'))
        OR (code_type = 'ROOM_TYPE' AND code IN ('BUNK', 'SINGLE_TWIN', 'DOUBLE'))
        OR (code_type = 'AMENITY' AND code IN ('FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE', 'PETS_ALLOWED'))
    )
);

INSERT INTO search_term (term, language, code_type, code) VALUES
    ('resort',                         'en', 'PROVIDER_TYPE', 'RESORT'),
    ('hotel',                          'en', 'PROVIDER_TYPE', 'HOTEL'),
    ('motel',                          'en', 'PROVIDER_TYPE', 'MOTEL_HOSTEL'),
    ('hostel',                         'en', 'PROVIDER_TYPE', 'MOTEL_HOSTEL'),
    ('homestay',                       'en', 'PROVIDER_TYPE', 'HOMESTAY'),
    ('home stay',                      'en', 'PROVIDER_TYPE', 'HOMESTAY'),
    ('bunk',                           'en', 'ROOM_TYPE',     'BUNK'),
    ('bunk bed',                       'en', 'ROOM_TYPE',     'BUNK'),
    ('dorm',                           'en', 'ROOM_TYPE',     'BUNK'),
    ('single',                         'en', 'ROOM_TYPE',     'SINGLE_TWIN'),
    ('single bed',                     'en', 'ROOM_TYPE',     'SINGLE_TWIN'),
    ('twin',                           'en', 'ROOM_TYPE',     'SINGLE_TWIN'),
    ('twin bed',                       'en', 'ROOM_TYPE',     'SINGLE_TWIN'),
    ('double',                         'en', 'ROOM_TYPE',     'DOUBLE'),
    ('double bed',                     'en', 'ROOM_TYPE',     'DOUBLE'),
    ('wifi',                           'en', 'AMENITY',       'FREE_WIFI'),
    ('wi fi',                          'en', 'AMENITY',       'FREE_WIFI'),
    ('free wifi',                      'en', 'AMENITY',       'FREE_WIFI'),
    ('free wi fi',                     'en', 'AMENITY',       'FREE_WIFI'),
    ('internet',                       'en', 'AMENITY',       'FREE_WIFI'),
    ('kitchen',                        'en', 'AMENITY',       'KITCHEN'),
    ('washing machine',                'en', 'AMENITY',       'WASHING_MACHINE'),
    ('laundry',                        'en', 'AMENITY',       'WASHING_MACHINE'),
    ('washer',                         'en', 'AMENITY',       'WASHING_MACHINE'),
    ('pets',                           'en', 'AMENITY',       'PETS_ALLOWED'),
    ('pet friendly',                   'en', 'AMENITY',       'PETS_ALLOWED'),
    ('pets allowed',                   'en', 'AMENITY',       'PETS_ALLOWED');
