-- V2_039: Add passbook_image to emp_bank_detail
ALTER TABLE emp_bank_detail ADD COLUMN IF NOT EXISTS passbook_image TEXT;
