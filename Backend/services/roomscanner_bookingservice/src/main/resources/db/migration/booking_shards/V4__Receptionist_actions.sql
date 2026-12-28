ALTER TABLE booking
    ADD COLUMN decided_at  TIMESTAMPTZ,   -- when the receptionist answered; NULL while it is waiting
    ADD COLUMN archived_at TIMESTAMPTZ;   -- when it was put away from the lists; its status stays the same

CREATE INDEX ix_booking_room ON booking (room_id, check_in);

-- The one way text is prepared for searching, the same as in the Catalogue: lower case, no accents, anything but
-- letters and digits is a space. "Nguyễn Thị Đào" becomes "nguyen thi dao".
CREATE FUNCTION search_text(value TEXT) RETURNS TEXT
LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
RETURN btrim(regexp_replace(
    translate(regexp_replace(normalize(lower(value), NFD), '[̀-ͯ]', '', 'g'), 'đĐ', 'dd'),
    '[^[:alnum:]]+', ' ', 'g'));
