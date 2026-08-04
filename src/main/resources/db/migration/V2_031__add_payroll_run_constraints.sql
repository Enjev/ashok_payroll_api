-- V2_031__add_payroll_run_constraints.sql
-- C2 fix: Prevent concurrent duplicate PayrollRun for same (pay_month, run_type)
-- H7 fix: Add version column for JPA optimistic locking on PayrollRun

-- ─────────────────────────────────────────────────────────────────────────────
-- H7: Add optimistic-lock version column to payroll_run
-- ─────────────────────────────────────────────────────────────────────────────
ALTER TABLE payroll_run
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- ─────────────────────────────────────────────────────────────────────────────
-- C2: Unique constraint on (pay_month, run_type) WHERE status <> 'REVERTED'
--
-- PostgreSQL partial unique index — only enforces uniqueness for active runs.
-- Reverted runs are excluded so the same month/type can be re-run after revert.
-- This is the DB-level race-condition guard that complements the app-level check
-- in PayrollRunService.createRun().
-- ─────────────────────────────────────────────────────────────────────────────
CREATE UNIQUE INDEX IF NOT EXISTS uq_payroll_run_active_month_type
    ON payroll_run (pay_month, run_type)
    WHERE status <> 'REVERTED';
