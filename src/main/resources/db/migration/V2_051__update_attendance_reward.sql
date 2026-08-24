ALTER TABLE master_attendance_reward DROP COLUMN IF EXISTS description;

ALTER TABLE master_attendance_reward ADD COLUMN IF NOT EXISTS salary_category_id INTEGER;
ALTER TABLE master_attendance_reward ADD COLUMN IF NOT EXISTS variable_type INTEGER DEFAULT 1;
ALTER TABLE master_attendance_reward ADD COLUMN IF NOT EXISTS variable_id INTEGER;

-- Optional: Add foreign key constraints if required by schema rules
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_att_reward_salary_cat') THEN
        ALTER TABLE master_attendance_reward ADD CONSTRAINT fk_att_reward_salary_cat FOREIGN KEY (salary_category_id) REFERENCES master_salary_category(id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_att_reward_variable') THEN
        ALTER TABLE master_attendance_reward ADD CONSTRAINT fk_att_reward_variable FOREIGN KEY (variable_id) REFERENCES master_variable(id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_att_reward_salary_cat ON master_attendance_reward(salary_category_id);
CREATE INDEX IF NOT EXISTS idx_att_reward_variable ON master_attendance_reward(variable_id);
