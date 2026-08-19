ALTER TABLE auth_user 
ADD COLUMN is_logged_in BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN last_active_at TIMESTAMP;

-- Create index for faster querying of active sessions
CREATE INDEX idx_auth_user_session_activity ON auth_user(is_logged_in, last_active_at);
