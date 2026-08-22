CREATE TABLE IF NOT EXISTS master_food_deduction (
    id SERIAL PRIMARY KEY,
    rule_name VARCHAR(255) NOT NULL,
    salary_category VARCHAR(100) NOT NULL,
    accommodation_provided INT NOT NULL DEFAULT 0,
    deduction_amount_per_day DECIMAL(10, 2) NOT NULL,
    deduct_on_leave INT NOT NULL DEFAULT 0,
    deduct_on_absent INT NOT NULL DEFAULT 1,
    status INT DEFAULT 1,
    created_date_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_food_deduction_status ON master_food_deduction(status);
CREATE INDEX IF NOT EXISTS idx_food_deduction_category ON master_food_deduction(salary_category);
