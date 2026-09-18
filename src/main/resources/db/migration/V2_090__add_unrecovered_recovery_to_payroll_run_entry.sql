-- V2_090 — Record the employer-side recovery that could not be taken this month.
--
-- SalaryFormula caps food and travel recoveries so they can never push net pay below zero.
-- The unrecovered balance was previously computed, announced in the payslip notes, and then
-- discarded — the note promised a recovery that nothing tracked.
--
-- This column makes the shortfall auditable and reportable. It is deliberately NOT consumed
-- automatically next month: carrying a balance forward changes how much an employee is paid
-- and is a payroll policy decision, not an engine default.

ALTER TABLE payroll_run_entry
    ADD COLUMN IF NOT EXISTS unrecovered_recovery NUMERIC(12,2);

COMMENT ON COLUMN payroll_run_entry.unrecovered_recovery IS
    'Food/travel recovery not deducted this month because it would have made net pay negative. Informational only — not auto-recovered.';
