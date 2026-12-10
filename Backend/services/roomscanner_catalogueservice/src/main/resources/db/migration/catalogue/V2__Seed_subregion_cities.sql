-- Cities a branch may be created in (PP-ROOM-S01).
-- The squad's countries, fixed by the lecturer: Vietnam (VN) and Australia (AU).
-- Time zones are IANA names; they decide the local "first day of stay" for review eligibility.
INSERT INTO city (city_id, name, country_code, time_zone) VALUES
    -- Vietnam
    ('VN-HAN', 'Hanoi',            'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-SGN', 'Ho Chi Minh City', 'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-DAD', 'Da Nang',          'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-HOI', 'Hoi An',           'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-HUE', 'Hue',              'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-NHA', 'Nha Trang',        'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-HLG', 'Ha Long',          'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-DLI', 'Da Lat',           'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-PQC', 'Phu Quoc',         'VN', 'Asia/Ho_Chi_Minh'),
    ('VN-VTR', 'Viet Tri',         'VN', 'Asia/Ho_Chi_Minh'),   -- Hung Kings' Temple Festival (CP SRS event example)
    -- Australia
    ('AU-SYD', 'Sydney',           'AU', 'Australia/Sydney'),
    ('AU-MEL', 'Melbourne',        'AU', 'Australia/Melbourne'),
    ('AU-BNE', 'Brisbane',         'AU', 'Australia/Brisbane'),
    ('AU-OOL', 'Gold Coast',       'AU', 'Australia/Brisbane'),
    ('AU-CNS', 'Cairns',           'AU', 'Australia/Brisbane'),
    ('AU-PER', 'Perth',            'AU', 'Australia/Perth'),
    ('AU-ADL', 'Adelaide',         'AU', 'Australia/Adelaide'),
    ('AU-CBR', 'Canberra',         'AU', 'Australia/Sydney'),
    ('AU-HBA', 'Hobart',           'AU', 'Australia/Hobart'),
    ('AU-DRW', 'Darwin',           'AU', 'Australia/Darwin');
