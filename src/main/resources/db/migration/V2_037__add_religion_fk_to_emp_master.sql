-- V2_037: Add religion_fk column to emp_master (FK to master_common_lookup)
ALTER TABLE emp_master ADD COLUMN IF NOT EXISTS religion_fk INTEGER;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_emp_master_religion') THEN
        ALTER TABLE emp_master ADD CONSTRAINT fk_emp_master_religion
            FOREIGN KEY (religion_fk) REFERENCES master_common_lookup(lookup_id);
    END IF;
END $$;
