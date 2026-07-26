CREATE TABLE master_work_capacity (
    capacity_id SERIAL PRIMARY KEY,
    capacity_name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    is_active INTEGER DEFAULT 1,
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(50),
    updated_date_time TIMESTAMP,
    updated_by VARCHAR(50)
);

CREATE UNIQUE INDEX idx_work_capacity_name ON master_work_capacity (LOWER(capacity_name));
