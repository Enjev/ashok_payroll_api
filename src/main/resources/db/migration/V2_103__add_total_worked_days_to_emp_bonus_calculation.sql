-- Flyway migration: Add total_worked_days to emp_bonus_calculation table
ALTER TABLE emp_bonus_calculation 
ADD COLUMN IF NOT EXISTS total_worked_days DECIMAL(10, 2) DEFAULT 0.00;

COMMENT ON COLUMN emp_bonus_calculation.total_worked_days IS 'Total worked days accumulated for bonus calculation period';
