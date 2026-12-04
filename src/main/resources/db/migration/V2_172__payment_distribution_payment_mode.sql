-- How a payment was made (NEFT, TRANSFER or CASH). Filled when salary is recorded from Payroll
-- Documents; payments saved from Payment Distribution leave it empty.
ALTER TABLE payment_distribution
    ADD COLUMN IF NOT EXISTS payment_mode VARCHAR(20) NULL;
