-- Migration: Add nullable shift_id foreign key to emp_attend_raw_punch
-- Allows empty/null values and manually selected shifts.

ALTER TABLE emp_attend_raw_punch
    ADD COLUMN IF NOT EXISTS shift_id INTEGER REFERENCES master_shift(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_punch_shift
    ON emp_attend_raw_punch(shift_id);
