CREATE TABLE IF NOT EXISTS sys_todo_item (
    id SERIAL PRIMARY KEY,
    user_id INT NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    is_completed BOOLEAN NOT NULL DEFAULT FALSE,
    todo_date DATE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_sys_todo_item_user ON sys_todo_item(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_todo_item_date ON sys_todo_item(user_id, todo_date);
