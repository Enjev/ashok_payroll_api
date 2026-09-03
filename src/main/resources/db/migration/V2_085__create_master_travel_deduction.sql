CREATE TABLE IF NOT EXISTS master_travel_deduction (
    id SERIAL PRIMARY KEY,
    salary_category_id INTEGER,
    variable_type INTEGER DEFAULT 2,
    variable_id INTEGER,
    accommodation_provided INT NOT NULL DEFAULT 0,
    deduction_amount_per_day DECIMAL(10, 2) NOT NULL,
    km_range_from DECIMAL(10, 2),
    km_range_to DECIMAL(10, 2),
    distance_type VARCHAR(50),
    status INT DEFAULT 1,
    created_date_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_travel_deduction_status ON master_travel_deduction(status);
CREATE INDEX IF NOT EXISTS idx_travel_deduction_salary_cat ON master_travel_deduction(salary_category_id);
CREATE INDEX IF NOT EXISTS idx_travel_deduction_variable ON master_travel_deduction(variable_id);
