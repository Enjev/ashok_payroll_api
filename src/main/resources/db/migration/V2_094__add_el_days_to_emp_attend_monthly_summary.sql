-- V2_094: Add el_days column to emp_attend_monthly_summary
ALTER TABLE emp_attend_monthly_summary 
ADD COLUMN IF NOT EXISTS el_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00;

COMMENT ON COLUMN emp_attend_monthly_summary.el_days IS 'Earned Leave (EL) days taken in the month';
