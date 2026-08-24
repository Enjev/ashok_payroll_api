CREATE TABLE IF NOT EXISTS master_salary_calculation_settings (
    id SERIAL PRIMARY KEY,
    salary_category_id INTEGER NOT NULL UNIQUE,
    salary_type VARCHAR(50) NOT NULL,
    calculation_type VARCHAR(50),
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_date_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100),
    CONSTRAINT fk_salary_calculation_category
        FOREIGN KEY (salary_category_id)
        REFERENCES master_salary_category(id)
        ON DELETE RESTRICT
);
