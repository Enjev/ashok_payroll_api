-- V2_030__fix_payroll_run_columns.sql
-- Fix column names to match BaseAuditEntity mappings

ALTER TABLE payroll_run RENAME COLUMN created_at TO created_date_time;
ALTER TABLE payroll_run RENAME COLUMN updated_at TO updated_date_time;

ALTER TABLE payroll_run_entry RENAME COLUMN created_at TO created_date_time;
ALTER TABLE payroll_run_entry RENAME COLUMN updated_at TO updated_date_time;

ALTER TABLE payroll_run_entry_line RENAME COLUMN created_at TO created_date_time;
ALTER TABLE payroll_run_entry_line RENAME COLUMN updated_at TO updated_date_time;
