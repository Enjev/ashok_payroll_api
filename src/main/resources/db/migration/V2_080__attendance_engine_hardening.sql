-- Attendance engine hardening.
--
-- 1. is_manual_override was added as a nullable column while the entity declares it NOT NULL, so a
--    row written outside JPA could hold NULL. NULL reads as "not overridden", which is the safe
--    default, but the schema and the entity disagreeing is a latent surprise.
UPDATE emp_attend_daily_summary SET is_manual_override = FALSE WHERE is_manual_override IS NULL;
ALTER TABLE emp_attend_daily_summary ALTER COLUMN is_manual_override SET DEFAULT FALSE;
ALTER TABLE emp_attend_daily_summary ALTER COLUMN is_manual_override SET NOT NULL;

-- 2. Overlapping roster rows made the "which shift is this employee on" lookup ambiguous, and an
--    ambiguous roster aborted punch recording for that employee. Both write paths now refuse to
--    create one; this index makes the check cheap and surfaces any overlap already in the data.
CREATE INDEX IF NOT EXISTS idx_roster_emp_window
    ON emp_shift_roster (emp_no, effective_from, effective_to);
