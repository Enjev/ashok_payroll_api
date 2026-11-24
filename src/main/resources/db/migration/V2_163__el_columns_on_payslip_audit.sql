-- Mirror the EL columns added to emp_payslip in V2_162 onto its Envers audit table.
--
-- EmpPayslip is @Audited, and with spring.jpa.hibernate.ddl-auto=validate the application refuses to
-- start when emp_payslip_aud lacks a column the entity has (the same failure V2_077 fixed):
--
--     Schema-validation: missing column [el_balance_days] in table [emp_payslip_aud]
--
-- V2_162 is already applied on staging, so this is a new migration rather than an edit to it.
-- Audit tables are nullable by design, so no NOT NULL or defaults.
ALTER TABLE emp_payslip_aud
    ADD COLUMN IF NOT EXISTS el_encashed_days NUMERIC(8,2),
    ADD COLUMN IF NOT EXISTS el_balance_days  NUMERIC(8,2),
    ADD COLUMN IF NOT EXISTS el_eligible      BOOLEAN;
