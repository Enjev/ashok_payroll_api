-- Migration: Add early punch window configuration to master_shift
-- Purpose: Allow configuring how many minutes BEFORE shift start/end an employee can punch in/out
-- earlyInMins  -> minutes before startTime an employee is allowed to punch IN
-- earlyOutMins -> minutes before endTime an employee is allowed to punch OUT
-- NULL means no restriction (system allows punch anytime)

ALTER TABLE master_shift
    ADD COLUMN early_in_mins  INT NULL,
    ADD COLUMN early_out_mins INT NULL;

COMMENT ON COLUMN master_shift.early_in_mins  IS 'Minutes before shift start time that punch-in is allowed. NULL = no restriction.';
COMMENT ON COLUMN master_shift.early_out_mins IS 'Minutes before shift end time that punch-out is allowed. NULL = no restriction.';
