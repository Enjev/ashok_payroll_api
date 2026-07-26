-- Add branch_name and ifsc_code columns to emp_bank_detail table
-- These fields are sent by frontend but were not being persisted

ALTER TABLE emp_bank_detail 
ADD COLUMN IF NOT EXISTS branch_name VARCHAR(100),
ADD COLUMN IF NOT EXISTS ifsc_code VARCHAR(11);

COMMENT ON COLUMN emp_bank_detail.branch_name IS 'Bank branch name';
COMMENT ON COLUMN emp_bank_detail.ifsc_code IS 'IFSC code of the bank branch';
