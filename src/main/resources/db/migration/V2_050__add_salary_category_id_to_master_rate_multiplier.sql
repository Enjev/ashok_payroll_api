ALTER TABLE master_rate_multiplier ADD COLUMN salary_category_id INT;
ALTER TABLE master_rate_multiplier ADD CONSTRAINT fk_mrm_salary_category FOREIGN KEY (salary_category_id) REFERENCES master_salary_category(id);
