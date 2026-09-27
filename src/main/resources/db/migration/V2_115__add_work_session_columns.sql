-- ════════════════════════════════════════════════════════════════════════════════════════════
--  Work sessions — how much of a day's span was not spent at work
--
--  A day has been measured as its first arrival to its last departure. For anybody who works two
--  stints in one day that counts the time between them as work: on 26 September 10535 worked
--  08:26-17:37 and 22:31-02:50, about 13.5 hours, and was paid 564 minutes of overtime on an
--  18-hour span.
--
--  From the work-sessions cutover the engine splits such a day into the stints the readers show,
--  and only the time inside them counts as worked or as overtime. These two columns record the
--  result on the day itself, so the correction queue can flag a split day without reloading its
--  punches, and so a disputed day can be explained from the row alone.
--
--  Both are NULL on days measured before the cutover, and on days the engine does not split.
-- ════════════════════════════════════════════════════════════════════════════════════════════

ALTER TABLE emp_attend_daily_summary
    ADD COLUMN IF NOT EXISTS session_count     INTEGER,
    ADD COLUMN IF NOT EXISTS unworked_gap_mins INTEGER;

COMMENT ON COLUMN emp_attend_daily_summary.session_count IS
    'Number of work sessions the day''s taps split into. NULL before the work-sessions cutover.';

COMMENT ON COLUMN emp_attend_daily_summary.unworked_gap_mins IS
    'Minutes between first-in and last-out that fall outside every work session, and so were '
    'neither counted as worked nor as overtime. 0 for a day that is one session; NULL before the '
    'work-sessions cutover.';
