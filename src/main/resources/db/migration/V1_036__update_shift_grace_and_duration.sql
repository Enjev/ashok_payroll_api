-- =====================================================
-- Migration: V1_036__update_shift_grace_and_duration.sql
-- Description: Update master_shift table to use time-based grace periods
--              and add work/break duration fields for attendance calculation
-- =====================================================

-- Add new duration columns
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS work_duration_mins INTEGER;
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS break_duration_mins INTEGER DEFAULT 0;

-- Drop deprecated columns (keep grace_in_time, grace_out_time which already exist)
ALTER TABLE master_shift DROP COLUMN IF EXISTS break_start_time;
ALTER TABLE master_shift DROP COLUMN IF EXISTS break_end_time;
ALTER TABLE master_shift DROP COLUMN IF EXISTS late_grace_mins;
ALTER TABLE master_shift DROP COLUMN IF EXISTS early_exit_grace_mins;

-- Add comments for documentation
COMMENT ON COLUMN master_shift.grace_in_time IS 'Grace time for late entry - employee marked late only after this time';
COMMENT ON COLUMN master_shift.grace_out_time IS 'Grace time for early exit - employee marked early exit only before this time';
COMMENT ON COLUMN master_shift.work_duration_mins IS 'Expected work duration in minutes';
COMMENT ON COLUMN master_shift.break_duration_mins IS 'Break duration in minutes';

