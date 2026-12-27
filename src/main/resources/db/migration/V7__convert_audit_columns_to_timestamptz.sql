-- BaseTimeEntity 의 생성 · 수정 시각을 Instant 로 바꾸면서 컬럼을 TIMESTAMPTZ 로 바꾼다.
-- 운영 DB 에는 기존 데이터가 없고, 개발 · 로컬 데이터는 정리 후 적용하므로 값 보정은 하지 않는다.
-- (남아 있는 값은 직전 서버 기본 타임존인 UTC 로 해석)
ALTER TABLE member_accounts
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'UTC';

ALTER TABLE member_profiles
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'UTC';

ALTER TABLE app_restrictions
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'UTC',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'UTC';
