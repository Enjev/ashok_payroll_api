-- ════════════════════════════════════════════════════════════════════════════════════════════
--  Shift inference — shadow-mode audit columns
--
--  The engine currently takes the day's shift from emp_shift_roster and measures every threshold
--  against it. The mill's reality is that people swap shifts without the roster being updated, so
--  the day gets judged on the wrong grace times, the wrong break and the wrong expected minutes.
--
--  The intended end state is that the punches decide the shift. Before changing how a single day
--  is paid, we run the new matcher alongside the old one and record what it WOULD have chosen.
--  Nothing here changes a verdict: shift_id keeps coming from the roster until the cutover.
--
--  Four columns rather than two, so the row is readable in both modes. During shadow mode
--  shift_id holds the rostered shift and inferred_shift_id holds the candidate; after the
--  cutover those roles swap. shift_source is what says which of them actually measured the day,
--  so a disputed day can always be explained without knowing which release produced it.
-- ════════════════════════════════════════════════════════════════════════════════════════════

ALTER TABLE emp_attend_daily_summary
    ADD COLUMN IF NOT EXISTS shift_source       VARCHAR(16),
    ADD COLUMN IF NOT EXISTS inferred_shift_id  INTEGER,
    ADD COLUMN IF NOT EXISTS rostered_shift_id  INTEGER,
    ADD COLUMN IF NOT EXISTS inference_score    INTEGER;

COMMENT ON COLUMN emp_attend_daily_summary.shift_source IS
    'Where shift_id came from: ROSTER, INFERRED or FALLBACK. Null on rows written before shift '
    'inference shipped.';

COMMENT ON COLUMN emp_attend_daily_summary.inferred_shift_id IS
    'The shift the punch times best match, by total edge distance |in-start| + |out-end|. '
    'Recorded even while the roster is still measuring the day, so the two can be compared over '
    'history before the cutover. Deliberately NOT a foreign key: it is an audit record of what '
    'was decided at the time, and must survive a shift being deleted or deactivated later.';

COMMENT ON COLUMN emp_attend_daily_summary.rostered_shift_id IS
    'What emp_shift_roster said for this employee on this date. Kept on the row because after the '
    'cutover the roster is no longer what shift_id holds, and the divergence report — who is '
    'working a shift other than the one they were allocated — needs both sides.';

COMMENT ON COLUMN emp_attend_daily_summary.inference_score IS
    'Total edge distance in minutes for the winning shift; 0 is an exact match on both punches. A '
    'large score means no shift really explains the punches, which is the condition the '
    'UNMATCHED_PUNCH flag was always meant to describe.';

-- The divergence report's only predicate. Partial, because the rows that matter are the few where
-- the two disagree, not the many where they do not.
CREATE INDEX IF NOT EXISTS ix_daily_summary_shift_divergence
    ON emp_attend_daily_summary (attend_date, inferred_shift_id, rostered_shift_id)
    WHERE inferred_shift_id IS NOT NULL
      AND rostered_shift_id IS NOT NULL
      AND inferred_shift_id <> rostered_shift_id;
