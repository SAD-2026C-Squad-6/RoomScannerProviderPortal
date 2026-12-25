ALTER TABLE accounts
    ADD COLUMN provider_type    VARCHAR(20),
    ADD COLUMN logo_storage_key VARCHAR(255),
    ADD COLUMN version          BIGINT NOT NULL DEFAULT 1,

    -- Null is allowed: the type is not asked at registration
    ADD CONSTRAINT ck_accounts_provider_type CHECK (
        provider_type IN ('RESORT', 'HOTEL', 'MOTEL_HOSTEL', 'HOMESTAY')
    );
