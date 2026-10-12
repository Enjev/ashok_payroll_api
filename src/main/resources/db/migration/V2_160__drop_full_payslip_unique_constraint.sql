-- Publishing a re-run month failed with:
--   duplicate key value violates unique constraint "uq_payslip_emp_month"
--   Key (emp_no, pay_month)=(10382, 2026-09) already exists
-- even though the earlier payslip was inactive (its run was recalled). V2_076 replaced the full
-- UNIQUE (emp_no, pay_month) with the partial index uq_payslip_emp_month_active, but the entity still
-- declared the full constraint, so databases where Hibernate re-created it (or where V2_076's drop
-- never took effect) kept it. Drop it again, and make sure the partial index exists.
ALTER TABLE emp_payslip DROP CONSTRAINT IF EXISTS uq_payslip_emp_month;
DROP INDEX IF EXISTS uq_payslip_emp_month;

CREATE UNIQUE INDEX IF NOT EXISTS uq_payslip_emp_month_active
    ON emp_payslip (emp_no, pay_month)
 WHERE is_active;
