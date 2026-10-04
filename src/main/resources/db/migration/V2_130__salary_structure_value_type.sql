-- A salary category component is either a percentage of basic or a fixed rupee amount.
-- Guarded: environments whose schema was built by Hibernate ddl-auto may already have the column.
ALTER TABLE master_salary_structure ADD COLUMN IF NOT EXISTS value_type VARCHAR(10);

-- Existing rows are intentionally left NULL: their intended type was never captured, so the
-- payroll engine keeps treating them as it does today (flat amount) until HR edits each category
-- and picks Percentage or Fixed. Once every row is set, this can be tightened to NOT NULL.
ALTER TABLE master_salary_structure DROP CONSTRAINT IF EXISTS chk_salary_struct_value_type;
ALTER TABLE master_salary_structure
    ADD CONSTRAINT chk_salary_struct_value_type CHECK (value_type IS NULL OR value_type IN ('PERCENTAGE', 'FIXED'));
