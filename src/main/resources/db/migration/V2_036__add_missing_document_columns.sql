-- Add missing document columns for employees safely using IF NOT EXISTS
ALTER TABLE emp_kyc_detail ADD COLUMN IF NOT EXISTS attachment_back TEXT;
ALTER TABLE emp_bank_detail ADD COLUMN IF NOT EXISTS passbook_image TEXT;
ALTER TABLE emp_master ADD COLUMN IF NOT EXISTS family_photo TEXT;
ALTER TABLE emp_family_detail ADD COLUMN IF NOT EXISTS uh_id_no VARCHAR(50);
