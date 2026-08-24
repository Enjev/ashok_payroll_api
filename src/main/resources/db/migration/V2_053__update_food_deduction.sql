ALTER TABLE master_food_deduction DROP COLUMN IF EXISTS rule_name;
ALTER TABLE master_food_deduction DROP COLUMN IF EXISTS salary_category;

ALTER TABLE master_food_deduction ADD COLUMN IF NOT EXISTS salary_category_id INTEGER;
ALTER TABLE master_food_deduction ADD COLUMN IF NOT EXISTS variable_type INTEGER DEFAULT 2;
ALTER TABLE master_food_deduction ADD COLUMN IF NOT EXISTS variable_id INTEGER;

CREATE INDEX IF NOT EXISTS idx_food_deduction_salary_cat ON master_food_deduction(salary_category_id);
CREATE INDEX IF NOT EXISTS idx_food_deduction_variable ON master_food_deduction(variable_id);
