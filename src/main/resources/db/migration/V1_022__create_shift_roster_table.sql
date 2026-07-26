-- TAMS: Create Employee Shift Roster Table

CREATE TABLE emp_shift_roster (
    roster_id SERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    shift_id INTEGER NOT NULL REFERENCES master_shift(id),
    branch_id INTEGER NOT NULL REFERENCES master_branch(branch_id),
    effective_from DATE NOT NULL,
    effective_to DATE,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_roster_emp ON emp_shift_roster(emp_no);
CREATE INDEX idx_roster_shift ON emp_shift_roster(shift_id);
CREATE INDEX idx_roster_branch ON emp_shift_roster(branch_id);
CREATE INDEX idx_roster_dates ON emp_shift_roster(effective_from, effective_to);

