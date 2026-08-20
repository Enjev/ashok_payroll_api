-- =============================================================================
-- V2_065: Add Optimistic Locking version column to monthly summary
-- =============================================================================
-- This version column ensures that the HR workflow is race-condition proof.
-- If Thread A tries to overwrite the record while Thread B is finalizing it,
-- Hibernate will throw an OptimisticLockException preventing the lost update.
-- =============================================================================

ALTER TABLE emp_attend_monthly_summary
    ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;

COMMENT ON COLUMN emp_attend_monthly_summary.version
    IS 'Optimistic locking version to prevent race conditions during attendance finalization';
