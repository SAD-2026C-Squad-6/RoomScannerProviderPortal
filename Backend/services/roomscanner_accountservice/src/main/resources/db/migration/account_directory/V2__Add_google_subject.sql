-- Google's permanent user ID; NULL for accounts registered by form
ALTER TABLE account_directory
    ADD COLUMN google_subject VARCHAR(255),
    ADD CONSTRAINT uq_account_directory_google_subject UNIQUE (google_subject);
