ALTER TABLE auth_user
ADD COLUMN IF NOT EXISTS is_logged_in BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS last_active_at TIMESTAMP;

-- Create index for faster querying of active sessions
CREATE INDEX IF NOT EXISTS idx_auth_user_session_activity ON auth_user(is_logged_in, last_active_at);
