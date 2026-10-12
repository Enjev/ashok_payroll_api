-- Publishing a month after a recall failed with:
--   duplicate key value violates unique constraint "uq_payslip_emp_month"
--
-- V2_076 meant to replace UNIQUE (emp_no, pay_month) with the partial unique index
-- uq_payslip_emp_month_active (WHERE is_active), so a recalled run's retained (deactivated) payslips can
-- sit alongside the republished one. In some databases the old uniqueness survived - as a constraint or
-- as a plain unique index with the same name, which DROP CONSTRAINT does not remove. Drop both forms
-- (idempotent) and make sure the partial index is in place. No duplicates can exist, because the old
-- uniqueness has been enforcing exactly this until now.
ALTER TABLE emp_payslip DROP CONSTRAINT IF EXISTS uq_payslip_emp_month;
DROP INDEX IF EXISTS uq_payslip_emp_month;

CREATE UNIQUE INDEX IF NOT EXISTS uq_payslip_emp_month_active
    ON emp_payslip (emp_no, pay_month)
 WHERE is_active;
