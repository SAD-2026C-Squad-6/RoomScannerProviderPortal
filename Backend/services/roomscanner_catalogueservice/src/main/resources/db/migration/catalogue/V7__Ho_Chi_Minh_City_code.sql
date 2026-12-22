-- City IDs agreed with CP (Squad Meetings 1 and 2): Ho Chi Minh City is VN-HCM, not VN-SGN.
-- The old row is renamed first because (name, country_code) is unique; branches move before it is deleted.
UPDATE city SET name = 'Ho Chi Minh City (old code)' WHERE city_id = 'VN-SGN';

INSERT INTO city (city_id, name, country_code, time_zone)
VALUES ('VN-HCM', 'Ho Chi Minh City', 'VN', 'Asia/Ho_Chi_Minh');

UPDATE branch SET city_id = 'VN-HCM' WHERE city_id = 'VN-SGN';

DELETE FROM city WHERE city_id = 'VN-SGN';
