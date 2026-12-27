CREATE TABLE member_avatar_uploads (
    id UUID PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES member_profiles (account_id) ON DELETE CASCADE,
    content_length BIGINT NOT NULL CHECK (content_length BETWEEN 1 AND 5242880),
    checksum_sha256 VARCHAR(44) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    completed BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX member_avatar_uploads_expires_at ON member_avatar_uploads (expires_at);
CREATE INDEX member_avatar_uploads_account_id ON member_avatar_uploads (account_id);
