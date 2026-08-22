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

-- Guarded: on the real staging DB, this table already existed (via ddl-auto)
-- with salary_category_id, never salary_category — V2_053 formalizes that
-- rename/redesign later in the chain.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_food_deduction' AND column_name = 'salary_category') THEN
        CREATE INDEX IF NOT EXISTS idx_food_deduction_category ON master_food_deduction(salary_category);
    END IF;
END $$;
