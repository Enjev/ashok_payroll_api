CREATE TABLE IF NOT EXISTS master_attendance_reward (
    id SERIAL PRIMARY KEY,
    description VARCHAR(255) NOT NULL,
    min_leaves DECIMAL(5, 2) NOT NULL,
    max_leaves DECIMAL(5, 2) NOT NULL,
    reward_amount DECIMAL(10, 2) NOT NULL,
    status INT DEFAULT 1,
    created_date_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_att_reward_status ON master_attendance_reward(status);
