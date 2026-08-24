CREATE TABLE IF NOT EXISTS master_recommendation (
    recommendation_id SERIAL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    phone_number VARCHAR(50) NOT NULL,
    is_active INTEGER NOT NULL DEFAULT 1,
    created_date_time TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100)
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_master_recommendation_name ON master_recommendation(LOWER(name));
