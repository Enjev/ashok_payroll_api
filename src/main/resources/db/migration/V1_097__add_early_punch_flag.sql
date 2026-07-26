-- ✅ Migration: Add early punch flag to track punches before shift start time
-- Date: 2026-04-29
-- Purpose: Flag punches recorded before employee's shift start time for audit and reporting

ALTER TABLE emp_attend_raw_punch 
ADD COLUMN is_early_punch BOOLEAN DEFAULT FALSE NOT NULL;

-- Add comment to the column (PostgreSQL syntax)
COMMENT ON COLUMN emp_attend_raw_punch.is_early_punch IS 'Flag for punches recorded before shift start time';

-- Create index for easy filtering of early punches
CREATE INDEX idx_early_punch ON emp_attend_raw_punch(is_early_punch);
