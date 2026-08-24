-- V2_030__fix_payroll_run_columns.sql
-- Fix column names to match BaseAuditEntity mappings
--
-- Guarded: on environments whose schema was built by Hibernate ddl-auto before
-- Flyway actually ran, these tables were already created with the target names
-- directly, so the unguarded renames fail with "column ... does not exist".

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'payroll_run' AND column_name = 'created_at') THEN
        ALTER TABLE payroll_run RENAME COLUMN created_at TO created_date_time;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'payroll_run' AND column_name = 'updated_at') THEN
        ALTER TABLE payroll_run RENAME COLUMN updated_at TO updated_date_time;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'payroll_run_entry' AND column_name = 'created_at') THEN
        ALTER TABLE payroll_run_entry RENAME COLUMN created_at TO created_date_time;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'payroll_run_entry' AND column_name = 'updated_at') THEN
        ALTER TABLE payroll_run_entry RENAME COLUMN updated_at TO updated_date_time;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'payroll_run_entry_line' AND column_name = 'created_at') THEN
        ALTER TABLE payroll_run_entry_line RENAME COLUMN created_at TO created_date_time;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'payroll_run_entry_line' AND column_name = 'updated_at') THEN
        ALTER TABLE payroll_run_entry_line RENAME COLUMN updated_at TO updated_date_time;
    END IF;
END $$;
