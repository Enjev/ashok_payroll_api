-- Sync missing columns in emp_master_aud to match EmpMaster entity and avoid Envers 500 errors

ALTER TABLE emp_master_aud ADD COLUMN IF NOT EXISTS user_id INTEGER;
ALTER TABLE emp_master_aud ADD COLUMN IF NOT EXISTS role_ids VARCHAR(255);
ALTER TABLE emp_master_aud ADD COLUMN IF NOT EXISTS status VARCHAR(20);
