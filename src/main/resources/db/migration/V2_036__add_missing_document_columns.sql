-- Add missing document columns for employees
ALTER TABLE emp_kyc_detail ADD COLUMN attachment_back TEXT;
ALTER TABLE emp_bank_detail ADD COLUMN passbook_image TEXT;
ALTER TABLE emp_master ADD COLUMN family_photo TEXT;
ALTER TABLE emp_family_detail ADD COLUMN uh_id_no VARCHAR(50);
