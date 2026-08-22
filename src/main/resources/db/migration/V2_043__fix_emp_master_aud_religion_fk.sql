-- V2_043: Rename religion to religion_fk in emp_master_aud to match EmpMaster entity and avoid Envers 500 errors
--
-- Guarded: on environments whose schema was built by Hibernate ddl-auto before
-- Flyway actually ran, the column was already created as religion_fk directly.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'emp_master_aud' AND column_name = 'religion') THEN
        ALTER TABLE emp_master_aud RENAME COLUMN religion TO religion_fk;
    END IF;
END $$;
