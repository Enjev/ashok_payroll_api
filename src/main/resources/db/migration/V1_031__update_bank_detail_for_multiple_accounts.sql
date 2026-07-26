-- Update emp_bank_detail to support multiple bank accounts per employee
-- Add account_type and is_primary fields

-- Remove unique constraint on emp_no to allow multiple bank accounts per employee
ALTER TABLE emp_bank_detail DROP CONSTRAINT IF EXISTS emp_bank_detail_emp_no_key;

-- Add account_type column (SALARY, REIMBURSEMENT)
ALTER TABLE emp_bank_detail 
ADD COLUMN IF NOT EXISTS account_type VARCHAR(20) DEFAULT 'SALARY';

-- Add is_primary column to identify the primary salary account
ALTER TABLE emp_bank_detail 
ADD COLUMN IF NOT EXISTS is_primary BOOLEAN DEFAULT FALSE;

-- Create index on emp_no for faster lookups
CREATE INDEX IF NOT EXISTS idx_bank_emp_no ON emp_bank_detail(emp_no);

-- Create index on account_type
CREATE INDEX IF NOT EXISTS idx_bank_account_type ON emp_bank_detail(account_type);

-- Create index on is_primary
CREATE INDEX IF NOT EXISTS idx_bank_is_primary ON emp_bank_detail(is_primary);

-- Update existing records to be primary salary accounts
UPDATE emp_bank_detail 
SET account_type = 'SALARY', is_primary = TRUE 
WHERE account_type IS NULL OR is_primary IS NULL;

-- Add comments for clarity
COMMENT ON COLUMN emp_bank_detail.account_type IS 'Account type: SALARY or REIMBURSEMENT';
COMMENT ON COLUMN emp_bank_detail.is_primary IS 'Is this the primary salary account for the employee';

