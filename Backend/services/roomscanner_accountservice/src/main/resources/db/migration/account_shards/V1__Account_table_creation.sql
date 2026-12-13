CREATE TABLE accounts (
    id               UUID         PRIMARY KEY,
    email            VARCHAR(254) NOT NULL,
    phone_dial_code  VARCHAR(5)   NOT NULL,
    phone_number     VARCHAR(12)  NOT NULL,
    country          VARCHAR(2)   NOT NULL,
    company_name     VARCHAR(100) NOT NULL,
    address          VARCHAR(255) NOT NULL,
    password_hash    VARCHAR(100),
    auth_provider    VARCHAR(20)  NOT NULL,
    role             VARCHAR(20)  NOT NULL,
    email_verified   BOOLEAN      NOT NULL,

    CONSTRAINT uq_accounts_email UNIQUE (email),
    CONSTRAINT uq_accounts_phone UNIQUE (phone_dial_code, phone_number),

    -- A password hash exists exactly for LOCAL accounts (SSO accounts have none)
    CONSTRAINT ck_accounts_password_by_provider CHECK (
        (auth_provider = 'LOCAL'  AND password_hash IS NOT NULL) OR
        (auth_provider <> 'LOCAL' AND password_hash IS NULL)
    )
);
