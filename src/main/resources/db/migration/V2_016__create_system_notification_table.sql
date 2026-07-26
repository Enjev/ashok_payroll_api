CREATE TABLE IF NOT EXISTS sys_notification (
    notification_id SERIAL PRIMARY KEY,
    user_id INT NOT NULL,
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    action_url VARCHAR(500),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_sys_notification_user ON sys_notification(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_notification_unread ON sys_notification(user_id, is_read);
