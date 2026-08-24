CREATE TABLE IF NOT EXISTS master_rate_multiplier (
    id SERIAL PRIMARY KEY,
    salary_category VARCHAR(50) NOT NULL,
    multiplier VARCHAR(20) NOT NULL,
    status INT DEFAULT 1,
    created_date_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_rate_multiplier_cat ON master_rate_multiplier(salary_category);
CREATE INDEX IF NOT EXISTS idx_rate_multiplier_status ON master_rate_multiplier(status);
