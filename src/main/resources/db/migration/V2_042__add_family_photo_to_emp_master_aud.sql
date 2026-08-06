-- Add family_photo column to emp_master_aud to match emp_master table
ALTER TABLE emp_master_aud ADD COLUMN IF NOT EXISTS family_photo TEXT;
