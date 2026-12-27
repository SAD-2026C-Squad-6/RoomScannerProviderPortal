-- The test account lives in shard 1 (Vietnam). Nothing is added when its email or phone is already registered
INSERT INTO account_directory (account_id, email, phone_dial_code, phone_number, shard_id)
VALUES ('00000000-0000-0000-0000-000000000001', 'test123@gmail.com', '+84', '900000001', 1)
ON CONFLICT DO NOTHING;
