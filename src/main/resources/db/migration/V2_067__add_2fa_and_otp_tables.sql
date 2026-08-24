-- Add 2FA fields to auth_user
ALTER TABLE auth_user 
ADD COLUMN IF NOT EXISTS is_2fa_enabled BOOLEAN NOT NULL DEFAULT TRUE,
ADD COLUMN IF NOT EXISTS failed_otp_attempts INT NOT NULL DEFAULT 0,
ADD COLUMN IF NOT EXISTS otp_lockout_until TIMESTAMP;

-- Create auth_otp_token table
CREATE TABLE IF NOT EXISTS auth_otp_token (
    id BIGSERIAL PRIMARY KEY,
    user_id INT NOT NULL,
    otp_code VARCHAR(10) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_auth_otp_token_user FOREIGN KEY (user_id) REFERENCES auth_user(user_id) ON DELETE CASCADE
);

-- Index for fetching active OTPs fast
CREATE INDEX IF NOT EXISTS idx_auth_otp_token_user ON auth_otp_token(user_id, used);
