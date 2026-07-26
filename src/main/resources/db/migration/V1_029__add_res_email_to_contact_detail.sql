-- Add res_email_id (residential email) to emp_contact_detail table

ALTER TABLE emp_contact_detail 
ADD COLUMN IF NOT EXISTS res_email_id VARCHAR(100);

COMMENT ON COLUMN emp_contact_detail.res_email_id IS 'Residential/personal email address';

