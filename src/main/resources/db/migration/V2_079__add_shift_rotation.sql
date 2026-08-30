-- =========================================================================================
-- Migration: V2_079__add_shift_rotation.sql
-- Rotational shifts.
--
-- The rotation rule lives on the shift itself: a shift is either fixed (General-1/2, which
-- never move) or rotational, in which case it knows the weekday the handover happens on and
-- the shift its people move to. Following passes_on_to_shift_id from any rotational shift
-- must return to the start having visited every rotational shift exactly once — that closed
-- loop is validated in MasterShiftService, because a chain that dead-ends would leave a crew
-- stranded and a shift unstaffed.
--
-- Nothing about employees is stored here: an employee's CURRENT emp_shift_roster row already
-- records where they sit on the loop, so the rotation job only has to close that row and open
-- the next one. source/is_locked exist so the job can tell its own rows from HR's and leave a
-- pinned employee (e.g. a supervisor who stays on days) where they are.
--
-- Written defensively (IF NOT EXISTS / catalog guards) because this schema was baselined at
-- 2.067 and earlier objects cannot be assumed to exist in any given environment.
-- =========================================================================================

-- ── master_shift: the rotation rule ──────────────────────────────────────────────────────
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS is_rotational         BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS rotation_weekday      VARCHAR(9);
ALTER TABLE master_shift ADD COLUMN IF NOT EXISTS passes_on_to_shift_id INTEGER;

COMMENT ON COLUMN master_shift.is_rotational IS
    'TRUE if employees on this shift move to another shift on the rotation weekday. FALSE = fixed shift (General).';
COMMENT ON COLUMN master_shift.rotation_weekday IS
    'java.time.DayOfWeek name (MONDAY..SUNDAY) the handover runs on. All rotational shifts must share one value.';
COMMENT ON COLUMN master_shift.passes_on_to_shift_id IS
    'The shift an employee on this shift moves to on the rotation weekday. Must close a loop over all rotational shifts.';

-- Self-referencing FK. Postgres has no ADD CONSTRAINT IF NOT EXISTS, so guard on the catalog.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_master_shift_passes_on_to'
    ) THEN
        ALTER TABLE master_shift
            ADD CONSTRAINT fk_master_shift_passes_on_to
            FOREIGN KEY (passes_on_to_shift_id) REFERENCES master_shift(id);
    END IF;
END $$;

-- A shift may not pass on to itself: a loop of one would "rotate" an employee onto the shift
-- they are already on, which reads as working but never actually moves anybody.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_master_shift_no_self_pass_on'
    ) THEN
        ALTER TABLE master_shift
            ADD CONSTRAINT ck_master_shift_no_self_pass_on
            CHECK (passes_on_to_shift_id IS NULL OR passes_on_to_shift_id <> id);
    END IF;
END $$;

-- A fixed shift must not carry rotation settings, or a later toggle would silently resurrect
-- a stale weekday / pass-on target that nobody reviewed.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_master_shift_rotation_fields'
    ) THEN
        ALTER TABLE master_shift
            ADD CONSTRAINT ck_master_shift_rotation_fields
            CHECK (is_rotational OR (rotation_weekday IS NULL AND passes_on_to_shift_id IS NULL));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_shift_rotational ON master_shift (is_rotational) WHERE is_rotational;

-- ── emp_shift_roster: who wrote the row, and may the job touch it ────────────────────────
ALTER TABLE emp_shift_roster ADD COLUMN IF NOT EXISTS source    VARCHAR(16) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE emp_shift_roster ADD COLUMN IF NOT EXISTS is_locked BOOLEAN     NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN emp_shift_roster.source IS
    'MANUAL = assigned by HR, ROTATION = written by the shift rotation job. The job only ever supersedes its own rows.';
COMMENT ON COLUMN emp_shift_roster.is_locked IS
    'TRUE pins the employee to this shift; the rotation job skips them while their team keeps rotating.';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_emp_shift_roster_source'
    ) THEN
        ALTER TABLE emp_shift_roster
            ADD CONSTRAINT ck_emp_shift_roster_source
            CHECK (source IN ('MANUAL', 'ROTATION'));
    END IF;
END $$;

-- The rotation job looks up "every roster row live on date D whose shift is rotational" once
-- per run; without this it is a full scan of the roster on a table that grows one row per
-- employee per week.
CREATE INDEX IF NOT EXISTS idx_roster_live_window ON emp_shift_roster (effective_from, effective_to, shift_id);
