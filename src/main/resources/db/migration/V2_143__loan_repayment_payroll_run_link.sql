-- Loan instalments are now deducted by payroll. When a run is published, each pending instalment
-- for the pay month is marked PAID and linked to that run, so that recalling the run can put exactly
-- those instalments (and the loan balance) back.
ALTER TABLE emp_loan_repayment ADD COLUMN IF NOT EXISTS payroll_run_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_emp_loan_repayment_run ON emp_loan_repayment (payroll_run_id);
CREATE INDEX IF NOT EXISTS idx_emp_loan_repayment_month_status ON emp_loan_repayment (pay_month, status);
