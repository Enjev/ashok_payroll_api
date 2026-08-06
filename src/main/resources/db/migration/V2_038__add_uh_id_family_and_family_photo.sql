-- V2_038: Add uh_id_no to family details and family_photo to emp_master
ALTER TABLE emp_family_detail ADD COLUMN IF NOT EXISTS uh_id_no VARCHAR(50);
ALTER TABLE emp_master ADD COLUMN IF NOT EXISTS family_photo TEXT;
