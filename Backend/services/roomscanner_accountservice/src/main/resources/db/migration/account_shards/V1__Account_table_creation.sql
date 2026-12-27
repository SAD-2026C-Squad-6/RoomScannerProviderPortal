CREATE TABLE accounts (
    id                UUID         PRIMARY KEY,
    email             VARCHAR(254) NOT NULL,
    phone_dial_code   VARCHAR(5)   NOT NULL,
    phone_number      VARCHAR(12)  NOT NULL,
    country           VARCHAR(2)   NOT NULL,
    company_name      VARCHAR(100) NOT NULL,
    address           VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(100),
    auth_provider     VARCHAR(20)  NOT NULL,
    role              VARCHAR(20)  NOT NULL,
    email_verified    BOOLEAN      NOT NULL,

    -- Profile page
    provider_type     VARCHAR(20),
    logo_storage_key  VARCHAR(255),
    version           BIGINT       NOT NULL DEFAULT 1,
    -- The last profile version that was sent to the Catalogue. 0 = never sent
    published_version BIGINT       NOT NULL DEFAULT 0,

    -- PMS subscription
    pms_starts_at     TIMESTAMPTZ,
    pms_ends_at       TIMESTAMPTZ,
    -- Payments already counted, so the same Stripe message never adds a second year
    pms_checkout_ids  TEXT[]       NOT NULL DEFAULT '{}',

    -- A password hash exists exactly for LOCAL accounts (SSO accounts have none)
    CONSTRAINT ck_accounts_password_by_provider CHECK (
        (auth_provider = 'LOCAL'  AND password_hash IS NOT NULL) OR
        (auth_provider <> 'LOCAL' AND password_hash IS NULL)
    ),

    -- Null is allowed: the type is not asked at registration
    CONSTRAINT ck_accounts_provider_type CHECK (
        provider_type IN ('RESORT', 'HOTEL', 'MOTEL_HOSTEL', 'HOMESTAY')
    )
);

CREATE INDEX ix_accounts_unpublished ON accounts (id)
    WHERE provider_type IS NOT NULL AND version > published_version;
