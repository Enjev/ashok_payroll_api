-- Update emp_contact_detail to support multiple addresses per employee
-- Add address_type and is_primary fields

-- Remove unique constraint on emp_no to allow multiple addresses per employee
ALTER TABLE emp_contact_detail DROP CONSTRAINT IF EXISTS emp_contact_detail_emp_no_key;

-- Remove unique constraint on email_id (same email can be used for permanent and current address)
ALTER TABLE emp_contact_detail DROP CONSTRAINT IF EXISTS emp_contact_detail_email_id_key;

-- Add address_type column (PERMANENT, CURRENT)
ALTER TABLE emp_contact_detail 
ADD COLUMN IF NOT EXISTS address_type VARCHAR(20) DEFAULT 'PERMANENT';

-- Add is_primary column to identify the primary contact address
ALTER TABLE emp_contact_detail 
ADD COLUMN IF NOT EXISTS is_primary BOOLEAN DEFAULT FALSE;

-- Create index on emp_no for faster lookups
CREATE INDEX IF NOT EXISTS idx_contact_emp_no ON emp_contact_detail(emp_no);

-- Create index on address_type
CREATE INDEX IF NOT EXISTS idx_contact_address_type ON emp_contact_detail(address_type);

-- Update existing records to be primary and permanent
UPDATE emp_contact_detail 
SET address_type = 'PERMANENT', is_primary = TRUE 
WHERE address_type IS NULL OR is_primary IS NULL;

-- Add comment for clarity
COMMENT ON COLUMN emp_contact_detail.address_type IS 'Address type: PERMANENT or CURRENT';
COMMENT ON COLUMN emp_contact_detail.is_primary IS 'Is this the primary contact address for the employee';

