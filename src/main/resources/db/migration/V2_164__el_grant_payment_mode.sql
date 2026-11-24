-- An EL grant is paid either on the month's payslip (PAYSLIP) or as its own payment through
-- Payment Distribution (SEPARATE). Existing grants were all payslip grants.
ALTER TABLE emp_el_encashment
    ADD COLUMN IF NOT EXISTS payment_mode            VARCHAR(10) NOT NULL DEFAULT 'PAYSLIP',
    ADD COLUMN IF NOT EXISTS payment_distribution_id BIGINT;
