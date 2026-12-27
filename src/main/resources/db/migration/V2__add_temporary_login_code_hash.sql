ALTER TABLE member_accounts
    ADD COLUMN temporary_code_hash VARCHAR(64),
    ADD CONSTRAINT member_accounts_temporary_code_hash_unique UNIQUE (temporary_code_hash),
    ADD CONSTRAINT member_accounts_temporary_code_hash_check CHECK (
        temporary_code_hash IS NULL
        OR (login_issuer = 'temporary' AND temporary_code_hash ~ '^[0-9a-f]{64}$')
    );
