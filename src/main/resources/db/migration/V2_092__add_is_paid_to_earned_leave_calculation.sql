-- Flyway migration: Add is_paid and calculation_date to emp_earned_leave_calculation
ALTER TABLE emp_earned_leave_calculation 
ADD COLUMN IF NOT EXISTS is_paid BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS calculation_date TIMESTAMP WITHOUT TIME ZONE NULL;

CREATE INDEX IF NOT EXISTS idx_el_calc_is_paid ON emp_earned_leave_calculation (is_paid);
CREATE INDEX IF NOT EXISTS idx_el_calc_year_is_paid ON emp_earned_leave_calculation (calculation_year, is_paid);
