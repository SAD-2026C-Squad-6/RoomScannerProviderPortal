-- The test account: sign in with test123@gmail.com (or +84 900000001) and the password "pass".
-- Every shard gets this row, but only the one in shard 1 (Vietnam) is used, because the directory points there
INSERT INTO accounts (id, email, phone_dial_code, phone_number, country, company_name, address,
                      password_hash, auth_provider, role, email_verified)
VALUES ('00000000-0000-0000-0000-000000000001', 'test123@gmail.com', '+84', '900000001', 'VN', 'user', '1 Test Street, Hue',
        '$2a$10$2I0t/Ah5YSXBtfGxxKZAJOArzRz9yU7EHBoENW451GnfTikmAZ7ES', 'LOCAL', 'USER', TRUE);
