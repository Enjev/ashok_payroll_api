-- Payroll is run in batches: a month may have several active runs, as long as no employee is in
-- more than one of them (enforced in PayrollRunService.createRun; one active payslip per
-- employee/month is still enforced by uq_payslip_emp_month_active).
DROP INDEX IF EXISTS uq_payroll_run_active_month;
DROP INDEX IF EXISTS uq_payroll_run_active_month_type;

CREATE INDEX IF NOT EXISTS idx_payroll_run_active_month
    ON payroll_run (pay_month, run_type)
 WHERE is_active;

COMMENT ON COLUMN payroll_run.is_active IS
    'A month may have several active runs (batches); an employee is in at most one. Reverting or discarding deactivates rather than deletes.';
