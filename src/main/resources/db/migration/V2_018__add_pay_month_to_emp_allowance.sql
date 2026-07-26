-- Add pay_month column to explicitly tie variable components to a specific payroll month
ALTER TABLE emp_allowance_deduction ADD COLUMN pay_month VARCHAR(7);

-- Populate existing records based on effective_from_date so data is not lost
UPDATE emp_allowance_deduction 
SET pay_month = TO_CHAR(effective_from_date, 'YYYY-MM') 
WHERE pay_month IS NULL;

-- Make pay_month nullable temporarily, but for future data we should probably enforce it if we want.
-- Actually, let's keep it nullable if there are fixed components in this table, but since this is for batch assignment, we leave it nullable for safety.
