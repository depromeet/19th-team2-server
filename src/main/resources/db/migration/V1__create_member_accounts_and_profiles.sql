CREATE TABLE member_accounts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    login_issuer TEXT NOT NULL,
    login_subject TEXT NOT NULL,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    UNIQUE (login_issuer, login_subject)
);

CREATE TABLE member_profiles (
    account_id BIGINT PRIMARY KEY REFERENCES member_accounts (id) ON DELETE CASCADE,
    hourly_rate_krw BIGINT NOT NULL CHECK (hourly_rate_krw BETWEEN 1 AND 5000000),
    nickname TEXT NOT NULL CHECK (char_length(nickname) BETWEEN 1 AND 20),
    avatar_id VARCHAR NOT NULL,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL
);
