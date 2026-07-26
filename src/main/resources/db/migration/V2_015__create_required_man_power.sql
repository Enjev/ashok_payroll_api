-- Migration: Create master_required_man_power table

CREATE TABLE IF NOT EXISTS master_required_man_power (
    id SERIAL PRIMARY KEY,
    division_id INTEGER NOT NULL REFERENCES master_common_lookup(lookup_id),
    department_id INTEGER NOT NULL REFERENCES master_common_lookup(lookup_id),
    shift_id INTEGER NOT NULL REFERENCES master_shift(id),
    man_power_needed INTEGER,
    weekoff_man_power INTEGER,
    absentees INTEGER,
    is_active BOOLEAN DEFAULT TRUE,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_required_man_power_div ON master_required_man_power(division_id);
CREATE INDEX IF NOT EXISTS idx_required_man_power_dept ON master_required_man_power(department_id);
CREATE INDEX IF NOT EXISTS idx_required_man_power_shift ON master_required_man_power(shift_id);
