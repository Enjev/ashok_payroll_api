-- Add missing columns to emp_attend_daily_summary
ALTER TABLE emp_attend_daily_summary ADD COLUMN permission_mins INTEGER DEFAULT 0;
ALTER TABLE emp_attend_daily_summary ADD COLUMN on_duty_mins INTEGER DEFAULT 0;
ALTER TABLE emp_attend_daily_summary ADD COLUMN on_duty_location VARCHAR(255);
