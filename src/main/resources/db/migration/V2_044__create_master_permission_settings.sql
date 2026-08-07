CREATE TABLE IF NOT EXISTS master_permission_settings (
    id SERIAL PRIMARY KEY,
    salary_category_id INT NOT NULL,
    is_permission_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    total_hours INT,
    slots INT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    
    created_by VARCHAR(50),
    created_at TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(50),
    updated_at TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    
    CONSTRAINT fk_perm_setting_salary_category FOREIGN KEY (salary_category_id) REFERENCES master_salary_category (id),
    CONSTRAINT uk_perm_setting_salary_category UNIQUE (salary_category_id)
);

CREATE INDEX IF NOT EXISTS idx_perm_setting_salary_cat ON master_permission_settings (salary_category_id);
