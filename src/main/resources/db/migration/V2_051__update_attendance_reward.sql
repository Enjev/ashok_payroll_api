ALTER TABLE master_attendance_reward DROP COLUMN IF EXISTS description;

ALTER TABLE master_attendance_reward ADD COLUMN IF NOT EXISTS salary_category_id INTEGER;
ALTER TABLE master_attendance_reward ADD COLUMN IF NOT EXISTS variable_type INTEGER DEFAULT 1;
ALTER TABLE master_attendance_reward ADD COLUMN IF NOT EXISTS variable_id INTEGER;

-- Optional: Add foreign key constraints if required by schema rules
-- ALTER TABLE master_attendance_reward ADD CONSTRAINT fk_att_reward_salary_cat FOREIGN KEY (salary_category_id) REFERENCES master_salary_category(id);
-- ALTER TABLE master_attendance_reward ADD CONSTRAINT fk_att_reward_variable FOREIGN KEY (variable_id) REFERENCES master_variable(id);

CREATE INDEX idx_att_reward_salary_cat ON master_attendance_reward(salary_category_id);
CREATE INDEX idx_att_reward_variable ON master_attendance_reward(variable_id);
