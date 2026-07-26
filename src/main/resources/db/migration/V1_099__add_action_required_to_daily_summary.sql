-- Migration: Add action-required tracking fields to emp_attend_daily_summary
-- Purpose: Track attendance records that need HR attention (missed punch, worked on leave/holiday/weekoff)
-- HR reviews and resolves these records in the Attendance Register "Needs Attention" view

ALTER TABLE emp_attend_daily_summary
    ADD COLUMN requires_action  BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN action_type      VARCHAR(50)  NULL,
    ADD COLUMN is_resolved      BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN resolved_by      VARCHAR(50)  NULL,
    ADD COLUMN resolved_at      TIMESTAMP    NULL;

-- Index for quick querying of unresolved action-required records
CREATE INDEX idx_summary_requires_action ON emp_attend_daily_summary (requires_action, is_resolved);

COMMENT ON COLUMN emp_attend_daily_summary.requires_action IS 'True if this attendance record needs HR review/action';
COMMENT ON COLUMN emp_attend_daily_summary.action_type     IS 'MISSED_IN | MISSED_OUT | WORKED_ON_LEAVE | WORKED_ON_HOLIDAY | WORKED_ON_WEEKOFF';
COMMENT ON COLUMN emp_attend_daily_summary.is_resolved     IS 'True once HR has reviewed and resolved this record';
COMMENT ON COLUMN emp_attend_daily_summary.resolved_by     IS 'emp_no of the HR/admin who resolved this record';
COMMENT ON COLUMN emp_attend_daily_summary.resolved_at     IS 'Timestamp when this record was resolved';
