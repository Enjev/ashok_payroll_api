-- Freshness tracking for the monthly attendance summary.
--
-- A DRAFT summary is a copy of numbers derived from daily attendance. Whenever a daily record,
-- a punch or an approved leave changes, the copy is out of date until it is re-aggregated. These
-- columns record that, so a stale summary can be shown to HR and can never be finalized.
--
--   is_stale             set when something under the month changed; cleared by consolidation
--   stale_since          when it first went stale (audit / UI)
--   last_consolidated_at when the numbers were last computed (taken BEFORE the daily rows are
--                        read, so an edit that lands mid-consolidation still reads as newer)
--
-- Existing rows are left is_stale = false with last_consolidated_at = their last update, so no
-- historic month is suddenly reported stale. FINALIZED months are never re-evaluated anyway.

ALTER TABLE emp_attend_monthly_summary
    ADD COLUMN IF NOT EXISTS is_stale             BOOLEAN   NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS stale_since          TIMESTAMP WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS last_consolidated_at TIMESTAMP WITHOUT TIME ZONE;

UPDATE emp_attend_monthly_summary
   SET last_consolidated_at = COALESCE(updated_date_time, created_date_time, CURRENT_TIMESTAMP)
 WHERE last_consolidated_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_monthly_summary_stale
    ON emp_attend_monthly_summary (summary_year, summary_month)
    WHERE is_stale = TRUE;
