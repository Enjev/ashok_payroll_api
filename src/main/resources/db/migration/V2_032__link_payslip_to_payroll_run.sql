-- V2_032__link_payslip_to_payroll_run.sql
-- C3 fix: Add payroll_run_id FK to emp_payslip so revertRun() can delete
-- ONLY the payslips produced by the specific run being reverted, instead of
-- blindly deleting all payslips for the pay_month.

-- Add the FK column (nullable for pre-existing payslips created before this migration)
ALTER TABLE emp_payslip
    ADD COLUMN IF NOT EXISTS payroll_run_id BIGINT;

-- Add FK constraint to payroll_run
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_payslip_payroll_run') THEN
        ALTER TABLE emp_payslip
            ADD CONSTRAINT fk_payslip_payroll_run
                FOREIGN KEY (payroll_run_id) REFERENCES payroll_run(id) ON DELETE SET NULL;
    END IF;
END $$;

-- Index for fast lookup by run (used by revertRun)
CREATE INDEX IF NOT EXISTS idx_payslip_payroll_run_id
    ON emp_payslip (payroll_run_id)
    WHERE payroll_run_id IS NOT NULL;
