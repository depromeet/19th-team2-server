CREATE TABLE app_restrictions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES member_accounts (id) ON DELETE CASCADE,
    client_request_id UUID NOT NULL,
    interval_minutes INTEGER NOT NULL CHECK (interval_minutes BETWEEN 1 AND 1440),
    restricted_days SMALLINT NOT NULL CHECK (restricted_days BETWEEN 1 AND 127),
    free_start TIME(0) WITHOUT TIME ZONE,
    free_end TIME(0) WITHOUT TIME ZONE,
    enabled BOOLEAN NOT NULL,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    UNIQUE (account_id, client_request_id),
    CHECK (
        (free_start IS NULL AND free_end IS NULL)
        OR (
            free_start IS NOT NULL AND free_end IS NOT NULL
            AND free_start <> free_end
            AND free_start < TIME '24:00' AND free_end < TIME '24:00'
            AND EXTRACT(SECOND FROM free_start) = 0 AND EXTRACT(SECOND FROM free_end) = 0
        )
    )
);

CREATE TABLE disabled_missions (
    account_id BIGINT NOT NULL REFERENCES member_accounts (id) ON DELETE CASCADE,
    mission_id VARCHAR NOT NULL,
    PRIMARY KEY (account_id, mission_id)
);
