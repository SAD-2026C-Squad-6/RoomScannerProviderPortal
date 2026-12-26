-- The last profile version that was sent to the Catalogue. 0 = never sent
ALTER TABLE accounts
    ADD COLUMN published_version BIGINT NOT NULL DEFAULT 0;

CREATE INDEX ix_accounts_unpublished ON accounts (id)
    WHERE provider_type IS NOT NULL AND version > published_version;
