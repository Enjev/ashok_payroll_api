-- Flyway migration: Create Bonus Master table
CREATE TABLE IF NOT EXISTS bonus_master (
    id BIGSERIAL PRIMARY KEY,
    branch_id INT NOT NULL,
    salary_category_id INT NOT NULL,
    from_month VARCHAR(20) NOT NULL,
    to_month VARCHAR(20) NOT NULL,
    bonus_percentage DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    ex_gratia DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    created_by VARCHAR(100) NULL,
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NULL,
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_bonus_master_branch_category UNIQUE (branch_id, salary_category_id),
    CONSTRAINT fk_bonus_master_branch FOREIGN KEY (branch_id) REFERENCES master_branch (branch_id) ON DELETE RESTRICT,
    CONSTRAINT fk_bonus_master_category FOREIGN KEY (salary_category_id) REFERENCES master_salary_category (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_bonus_master_branch ON bonus_master (branch_id);
CREATE INDEX IF NOT EXISTS idx_bonus_master_category ON bonus_master (salary_category_id);