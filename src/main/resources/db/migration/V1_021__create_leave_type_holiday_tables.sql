-- TAMS: Create Leave Type and Holiday Master Tables

-- MASTER_LEAVE_TYPE: Leave type definitions with policy rules
CREATE TABLE master_leave_type (
    leave_type_id SERIAL PRIMARY KEY,
    leave_code VARCHAR(20) NOT NULL UNIQUE,
    leave_name VARCHAR(100) NOT NULL,
    is_paid BOOLEAN DEFAULT TRUE NOT NULL,
    yearly_quota INTEGER DEFAULT 0 NOT NULL,
    is_carry_forward BOOLEAN DEFAULT FALSE NOT NULL,
    max_carry_forward_days INTEGER DEFAULT 0,
    is_encashable BOOLEAN DEFAULT FALSE NOT NULL,
    max_encash_days INTEGER DEFAULT 0,
    max_consecutive_days INTEGER,
    min_days_notice INTEGER DEFAULT 0,
    requires_attachment BOOLEAN DEFAULT FALSE NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_leave_type_code ON master_leave_type(leave_code);
CREATE INDEX idx_leave_type_active ON master_leave_type(is_active);

-- MASTER_HOLIDAY: Branch-specific holiday calendar
CREATE TABLE master_holiday (
    holiday_id SERIAL PRIMARY KEY,
    branch_id INTEGER NOT NULL REFERENCES master_branch(branch_id),
    holiday_date DATE NOT NULL,
    holiday_name VARCHAR(100) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT uk_holiday_branch_date UNIQUE (branch_id, holiday_date)
);

CREATE INDEX idx_holiday_branch ON master_holiday(branch_id);
CREATE INDEX idx_holiday_date ON master_holiday(holiday_date);
CREATE INDEX idx_holiday_active ON master_holiday(is_active);

