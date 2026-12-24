CREATE TABLE apple_refresh_tokens (
    account_id BIGINT PRIMARY KEY REFERENCES member_accounts (id) ON DELETE CASCADE,
    refresh_token TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
