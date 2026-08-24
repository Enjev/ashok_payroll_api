ALTER TABLE master_rate_multiplier ADD COLUMN IF NOT EXISTS salary_category_id INT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_mrm_salary_category') THEN
        ALTER TABLE master_rate_multiplier ADD CONSTRAINT fk_mrm_salary_category FOREIGN KEY (salary_category_id) REFERENCES master_salary_category(id);
    END IF;
END $$;
