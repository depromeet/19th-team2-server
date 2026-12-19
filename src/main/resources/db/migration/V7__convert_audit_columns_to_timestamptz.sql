-- BaseTimeEntity 의 생성 · 수정 시각을 Instant 로 바꾸면서 시간대 정보가 있는 TIMESTAMPTZ 로 옮긴다.
-- 기존 값은 서버 기본 타임존이 Asia/Seoul 이던 때 기록됐으므로 KST 로 해석한다.
ALTER TABLE member_accounts
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'Asia/Seoul';

ALTER TABLE member_profiles
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'Asia/Seoul';

ALTER TABLE app_restrictions
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE 'Asia/Seoul',
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at AT TIME ZONE 'Asia/Seoul';
