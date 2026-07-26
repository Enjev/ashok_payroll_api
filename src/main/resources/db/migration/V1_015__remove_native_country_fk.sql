-- Remove native country foreign key column from emp_master table
-- Native state is sufficient; country can be inferred from state

ALTER TABLE emp_master DROP COLUMN IF EXISTS native_country_fk;
