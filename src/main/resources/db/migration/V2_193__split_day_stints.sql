-- A split day's stints, as HR settled them in Attendance Correction. The day used to keep a single
-- in and out, so correcting one stint overwrote the other. Only adds empty columns: no existing day
-- is changed.
ALTER TABLE emp_attend_decide_staging
    ADD COLUMN IF NOT EXISTS decided_stints JSONB;

ALTER TABLE emp_attend_daily_summary
    ADD COLUMN IF NOT EXISTS approved_stints JSONB;

COMMENT ON COLUMN emp_attend_decide_staging.decided_stints IS
    'Stints the reviewer entered: [{"inTime","outTime","counted"}]. NULL when the day was not decided by stint.';

COMMENT ON COLUMN emp_attend_daily_summary.approved_stints IS
    'Stints of the approved correction, same shape. NULL when the day was not decided by stint.';
