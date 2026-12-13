CREATE TABLE account_directory (
    account_id       UUID         PRIMARY KEY,
    email            VARCHAR(254) NOT NULL,
    phone_dial_code  VARCHAR(5)   NOT NULL,
    phone_number     VARCHAR(12)  NOT NULL,
    shard_id         SMALLINT     NOT NULL,

    CONSTRAINT uq_account_directory_email UNIQUE (email),
    CONSTRAINT uq_account_directory_phone UNIQUE (phone_dial_code, phone_number)
);