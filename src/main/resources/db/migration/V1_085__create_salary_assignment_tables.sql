-- Salary assignment (canonical salary record) + variables
-- Note: V1_084 is reserved by add_role_display_name_to_auth_role.sql

-- Drop constraints from old table names if they exist
ALTER TABLE IF EXISTS emp_salary_assignment DROP CONSTRAINT IF EXISTS uq_salary_assignment_emp_eff CASCADE;
ALTER TABLE IF EXISTS emp_salary_assignment DROP CONSTRAINT IF EXISTS uq_salary_var_assignment_variable CASCADE;

-- Drop existing tables if they exist (respecting foreign key dependencies)
DROP TABLE IF EXISTS salary_assignment_aud CASCADE;
DROP TABLE IF EXISTS salary_assignment_variable CASCADE;
DROP TABLE IF EXISTS salary_assignment CASCADE;
DROP TABLE IF EXISTS emp_salary_assignment CASCADE;

CREATE TABLE IF NOT EXISTS salary_assignment (
    id                  BIGSERIAL PRIMARY KEY,
    emp_no              VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    category_id         INTEGER NOT NULL REFERENCES master_salary_category(id),
    basic_salary        NUMERIC(15,2) NOT NULL CHECK (basic_salary > 0),
    increment_amount    NUMERIC(15,2) DEFAULT 0,
    effective_date      DATE NOT NULL DEFAULT CURRENT_DATE,
    effective_to        DATE,
    status              VARCHAR(20) DEFAULT 'ACTIVE'
                          CHECK (status IN ('PENDING', 'PENDING_APPROVAL', 'ACTIVE', 'REVISED', 'INACTIVE', 'REJECTED')),
    approved_by         VARCHAR(10) REFERENCES emp_master(emp_no),
    approved_at         TIMESTAMP,
    rejection_reason    VARCHAR(255),
    is_percentage_mode  BOOLEAN DEFAULT TRUE,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP,
    CONSTRAINT uq_salary_assignment_emp_eff UNIQUE (emp_no, effective_date)
);

CREATE INDEX IF NOT EXISTS idx_salary_assignment_emp        ON salary_assignment(emp_no);
CREATE INDEX IF NOT EXISTS idx_salary_assignment_status     ON salary_assignment(status);
CREATE INDEX IF NOT EXISTS idx_salary_assignment_eff_date   ON salary_assignment(effective_date);
CREATE INDEX IF NOT EXISTS idx_salary_assignment_category   ON salary_assignment(category_id);
CREATE UNIQUE INDEX IF NOT EXISTS idx_salary_assignment_one_active
  ON salary_assignment(emp_no)
  WHERE effective_to IS NULL AND status = 'ACTIVE';

CREATE TABLE IF NOT EXISTS salary_assignment_variable (
    id                      BIGSERIAL PRIMARY KEY,
    salary_assignment_id    BIGINT NOT NULL REFERENCES salary_assignment(id) ON DELETE CASCADE,
    variable_id             INTEGER NOT NULL REFERENCES master_variable(id),
    variable_name           VARCHAR(100) NOT NULL,
    calculated_amount       NUMERIC(12,2) NOT NULL CHECK (calculated_amount > 0),
    created_by              VARCHAR(100),
    created_date_time       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by              VARCHAR(100),
    updated_date_time       TIMESTAMP,
    CONSTRAINT uq_salary_var_assignment_variable UNIQUE (salary_assignment_id, variable_id)
);

CREATE INDEX IF NOT EXISTS idx_salary_var_assignment   ON salary_assignment_variable(salary_assignment_id);
CREATE INDEX IF NOT EXISTS idx_salary_var_variable     ON salary_assignment_variable(variable_id);

-- Audit table for salary_assignment
CREATE TABLE IF NOT EXISTS salary_assignment_aud (
    id              BIGINT NOT NULL,
    rev             INTEGER NOT NULL REFERENCES revinfo(rev),
    revtype         SMALLINT,
    emp_no          VARCHAR(10),
    category_id     INTEGER,
    basic_salary    NUMERIC(15,2),
    increment_amount NUMERIC(15,2),
    effective_date  DATE,
    effective_to    DATE,
    status          VARCHAR(20),
    approved_by     VARCHAR(10),
    approved_at     TIMESTAMP,
    rejection_reason VARCHAR(255),
    is_percentage_mode BOOLEAN,
    PRIMARY KEY (id, rev)
);
CREATE INDEX IF NOT EXISTS idx_salary_assignment_aud_rev ON salary_assignment_aud(rev);
CREATE INDEX IF NOT EXISTS idx_salary_assignment_aud_emp ON salary_assignment_aud(emp_no);
