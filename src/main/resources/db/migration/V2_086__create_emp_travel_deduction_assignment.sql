-- Migration: Create Employee Travel Deduction Assignment table
-- Purpose: Support assigning Travel Deduction rules to multiple employees

CREATE TABLE IF NOT EXISTS emp_travel_deduction_assignment (
    id BIGSERIAL PRIMARY KEY,
    travel_deduction_id INTEGER NOT NULL REFERENCES master_travel_deduction(id) ON DELETE RESTRICT,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no) ON DELETE RESTRICT,
    effective_from DATE,
    effective_to DATE,
    status VARCHAR(20) DEFAULT 'ACTIVE',
    created_date_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100),
    CONSTRAINT uk_emp_travel_deduction UNIQUE (travel_deduction_id, emp_no)
);

CREATE INDEX IF NOT EXISTS idx_emp_td_assignment_td_id ON emp_travel_deduction_assignment(travel_deduction_id);
CREATE INDEX IF NOT EXISTS idx_emp_td_assignment_emp_no ON emp_travel_deduction_assignment(emp_no);
CREATE INDEX IF NOT EXISTS idx_emp_td_assignment_status ON emp_travel_deduction_assignment(status);
CREATE INDEX IF NOT EXISTS idx_emp_td_assignment_lookup ON emp_travel_deduction_assignment(travel_deduction_id, emp_no, status);
