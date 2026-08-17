-- ============================================================
-- V2_060: Add session_version to auth_user
-- ============================================================
-- Purpose: Enables the "single active session" security pattern.
--          Every login increments this counter, invalidating all
--          previously issued JWTs for that user.
-- Impact:  Non-breaking. Existing rows get the safe default of 1.
-- ============================================================

ALTER TABLE auth_user
    ADD COLUMN IF NOT EXISTS session_version INTEGER NOT NULL DEFAULT 1;
