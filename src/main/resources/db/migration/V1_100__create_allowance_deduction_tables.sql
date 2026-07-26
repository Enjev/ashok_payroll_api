-- Create emp_allowance_deduction table (final batch assignment model for employee allowances/deductions)
-- This table supports batch assignments with direct variable references
-- Note: Refactoring from V1_102 (variable assignment model) is incorporated here - table created with variable_name directly, no allowance_deduction_id column
CREATE TABLE emp_allowance_deduction (
    id                      BIGSERIAL PRIMARY KEY,
    assign_id               INTEGER NOT NULL,  -- Batch grouping ID (multiple employees per batch)
    emp_no                  VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    variable_id             INTEGER REFERENCES master_variable(id),  -- Reference to master_variable
    variable_type           VARCHAR(20),  -- ALLOWANCE or DEDUCTION
    variable_name           VARCHAR(100) NOT NULL,  -- Human-readable name (e.g., "House Rent Allowance")
    amount                  NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    effective_from_date     DATE NOT NULL,
    status                  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_by              VARCHAR(100),
    created_date_time       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by              VARCHAR(100),
    updated_date_time       TIMESTAMP,
    CONSTRAINT uk_emp_assign_mapping UNIQUE (assign_id, emp_no)  -- One assignment per employee per batch
);

-- Create sequence for assign_id batch IDs
CREATE SEQUENCE IF NOT EXISTS emp_allowance_deduction_assign_id_seq;

-- Create indexes for performance
CREATE INDEX idx_emp_allowance_deduction_assign_id   ON emp_allowance_deduction(assign_id);
CREATE INDEX idx_emp_allowance_deduction_emp_no      ON emp_allowance_deduction(emp_no);
CREATE INDEX idx_emp_allowance_deduction_variable_id ON emp_allowance_deduction(variable_id);
CREATE INDEX idx_emp_allowance_deduction_status      ON emp_allowance_deduction(status);
CREATE INDEX idx_emp_allowance_deduction_eff_date    ON emp_allowance_deduction(effective_from_date);



