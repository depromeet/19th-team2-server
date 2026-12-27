CREATE TABLE mission_attempts (
    account_id BIGINT NOT NULL REFERENCES member_accounts (id) ON DELETE CASCADE,
    attempt_id UUID NOT NULL,
    mission_id VARCHAR NOT NULL,
    completed BOOLEAN NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (account_id, attempt_id)
);

CREATE INDEX mission_attempts_account_occurred_at ON mission_attempts (account_id, occurred_at);

CREATE TABLE app_stop_attempts (
    account_id BIGINT NOT NULL REFERENCES member_accounts (id) ON DELETE CASCADE,
    attempt_id UUID NOT NULL,
    stop_selected BOOLEAN NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (account_id, attempt_id)
);

CREATE INDEX app_stop_attempts_account_occurred_at ON app_stop_attempts (account_id, occurred_at);
