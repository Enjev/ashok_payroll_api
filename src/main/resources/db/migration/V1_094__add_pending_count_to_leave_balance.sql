-- Add pending_count column to emp_leave_balance table
-- This column tracks leave days that are applied but not yet approved.
ALTER TABLE emp_leave_balance ADD COLUMN IF NOT EXISTS pending_count NUMERIC(5, 2) NOT NULL DEFAULT 0.00;

-- Update existing records to have 0.00 (already handled by DEFAULT, but explicit for clarity)
UPDATE emp_leave_balance SET pending_count = 0.00 WHERE pending_count IS NULL;
