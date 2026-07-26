-- Authentication & Authorization Tables

-- AUTH_USER: User accounts linked to employees
CREATE TABLE auth_user (
    user_id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL UNIQUE REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    username VARCHAR(50) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    last_login_at TIMESTAMP,
    password_last_changed TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    force_pw_change BOOLEAN DEFAULT TRUE,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_auth_user_username ON auth_user(username);
CREATE INDEX idx_auth_user_emp_no ON auth_user(emp_no);
CREATE INDEX idx_auth_user_active ON auth_user(is_active);

-- AUTH_ROLE: System roles
CREATE TABLE auth_role (
    role_id SERIAL PRIMARY KEY,
    role_code VARCHAR(50) NOT NULL UNIQUE,
    role_description VARCHAR(255),
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_auth_role_code ON auth_role(role_code);

-- AUTH_PERMISSION: Granular permissions
CREATE TABLE auth_permission (
    perm_id SERIAL PRIMARY KEY,
    perm_code VARCHAR(50) NOT NULL UNIQUE,
    perm_group VARCHAR(50),
    description VARCHAR(255),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_auth_permission_code ON auth_permission(perm_code);
CREATE INDEX idx_auth_permission_group ON auth_permission(perm_group);

-- AUTH_USER_ROLE: User-to-Role mapping (junction table)
CREATE TABLE auth_user_role (
    ur_id SERIAL PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES auth_user(user_id) ON DELETE CASCADE,
    role_id INTEGER NOT NULL REFERENCES auth_role(role_id) ON DELETE CASCADE,
    assigned_date DATE DEFAULT CURRENT_DATE,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT unique_user_role UNIQUE (user_id, role_id)
);

CREATE INDEX idx_user_role_user ON auth_user_role(user_id);
CREATE INDEX idx_user_role_role ON auth_user_role(role_id);

-- AUTH_ROLE_PERMISSION: Role-to-Permission mapping (junction table)
CREATE TABLE auth_role_permission (
    rp_id SERIAL PRIMARY KEY,
    role_id INTEGER NOT NULL REFERENCES auth_role(role_id) ON DELETE CASCADE,
    perm_id INTEGER NOT NULL REFERENCES auth_permission(perm_id) ON DELETE CASCADE,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT unique_role_permission UNIQUE (role_id, perm_id)
);

CREATE INDEX idx_role_permission_role ON auth_role_permission(role_id);
CREATE INDEX idx_role_permission_perm ON auth_role_permission(perm_id);

-- Password History Table (for password policy enforcement)
CREATE TABLE auth_password_history (
    id SERIAL PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES auth_user(user_id) ON DELETE CASCADE,
    password_hash VARCHAR(255) NOT NULL,
    changed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_password_history_user ON auth_password_history(user_id);

