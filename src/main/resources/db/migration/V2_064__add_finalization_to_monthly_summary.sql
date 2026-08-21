-- =============================================================================
-- V2_064: Add finalization audit columns to emp_attend_monthly_summary
-- =============================================================================
-- These columns support the attendance finalization gate that was added
-- in MonthlyAttendanceConsolidationService.finalizeForEmployee():
--   • finalized_by  — username of the HR/admin who finalized the record
--   • finalized_at  — exact timestamp of finalization
--
-- Both are nullable so that DRAFT rows (not yet finalized) are unaffected.
-- =============================================================================

ALTER TABLE emp_attend_monthly_summary
    ADD COLUMN IF NOT EXISTS finalized_by  VARCHAR(100),
    ADD COLUMN IF NOT EXISTS finalized_at  TIMESTAMP;

COMMENT ON COLUMN emp_attend_monthly_summary.finalized_by
    IS 'Username of the HR/admin who finalized this monthly summary (NULL while DRAFT)';
COMMENT ON COLUMN emp_attend_monthly_summary.finalized_at
    IS 'Timestamp when this monthly summary was finalized and locked for payroll (NULL while DRAFT)';

-- Partial index: fast lookup of finalized records for a given month.
-- The payroll engine gate query uses this index every time a payroll run is built.
CREATE INDEX IF NOT EXISTS idx_monthly_summary_finalized
    ON emp_attend_monthly_summary (summary_year, summary_month)
    WHERE status = 'FINALIZED';
