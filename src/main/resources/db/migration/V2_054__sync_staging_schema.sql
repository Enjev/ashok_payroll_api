-- =================================================================================
-- Flyway Migration Script: Sync Production Schema with Staging
-- (Data types have been verified against EmpMaster.java and MasterBranch.java)
-- =================================================================================

-- ---------------------------------------------------------
-- 1. CREATE MISSING TABLES (Present in Staging, missing in Prod)
-- ---------------------------------------------------------

-- Create: emp_attend_monthly_summary
CREATE TABLE IF NOT EXISTS emp_attend_monthly_summary (
    monthly_summary_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL,
    branch_id INTEGER NOT NULL,
    summary_year INTEGER NOT NULL,
    summary_month INTEGER NOT NULL,
    total_working_days INTEGER,
    present_days NUMERIC(8, 2) DEFAULT 0.00,
    absent_days NUMERIC(8, 2) DEFAULT 0.00,
    leave_days NUMERIC(8, 2) DEFAULT 0.00,
    holiday_days INTEGER DEFAULT 0,
    week_off_days INTEGER DEFAULT 0,
    on_duty_days NUMERIC(8, 2) DEFAULT 0.00,
    half_day_count INTEGER DEFAULT 0,
    total_work_hours NUMERIC(12, 2) DEFAULT 0.00,
    lop_days NUMERIC(8, 2) DEFAULT 0.00,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    
    -- Audit fields from BaseAuditEntity
    created_by VARCHAR(50),
    created_date TIMESTAMP,
    last_modified_by VARCHAR(50),
    last_modified_date TIMESTAMP
);

-- Safely add constraints (PostgreSQL doesn't support 'ADD CONSTRAINT IF NOT EXISTS' directly)
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uk_monthly_summary_emp_ym') THEN
        ALTER TABLE emp_attend_monthly_summary ADD CONSTRAINT uk_monthly_summary_emp_ym UNIQUE (emp_no, summary_year, summary_month);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_monthly_summary_emp') THEN
        ALTER TABLE emp_attend_monthly_summary ADD CONSTRAINT fk_monthly_summary_emp FOREIGN KEY (emp_no) REFERENCES emp_master(emp_no);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_monthly_summary_branch') THEN
        ALTER TABLE emp_attend_monthly_summary ADD CONSTRAINT fk_monthly_summary_branch FOREIGN KEY (branch_id) REFERENCES master_branch(branch_id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_monthly_summary_emp ON emp_attend_monthly_summary (emp_no);
CREATE INDEX IF NOT EXISTS idx_monthly_summary_ym ON emp_attend_monthly_summary (summary_year, summary_month);
CREATE INDEX IF NOT EXISTS idx_monthly_summary_status ON emp_attend_monthly_summary (status);


-- Create: master_required_man_power_aud (Hibernate Envers Audit Table)
CREATE TABLE IF NOT EXISTS master_required_man_power_aud (
    id INTEGER NOT NULL,
    rev INTEGER NOT NULL,
    revtype SMALLINT,
    division_id INTEGER,
    department_id INTEGER,
    shift_id INTEGER,
    man_power_needed INTEGER,
    weekoff_man_power INTEGER,
    absentees INTEGER,
    is_active BOOLEAN,
    
    PRIMARY KEY (id, rev)
);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_req_man_power_revinfo') THEN
        ALTER TABLE master_required_man_power_aud ADD CONSTRAINT fk_req_man_power_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev);
    END IF;
END $$;


-- ---------------------------------------------------------
-- 2. DROP ORPHANED TABLES (Present in Prod, missing in Staging)
-- ---------------------------------------------------------
-- Note: The legacy leave tables (`emp_leave_req_header` and `emp_leave_req_detail`) 
-- are safe to drop because their data was already migrated to `emp_leave_request` 
-- in migration V1_043_1.

DROP TABLE IF EXISTS emp_leave_req_detail CASCADE;
DROP TABLE IF EXISTS emp_leave_req_header CASCADE;
DROP TABLE IF EXISTS emp_salary_assignment_aud CASCADE;
DROP TABLE IF EXISTS master_fin_registry CASCADE;
DROP TABLE IF EXISTS master_machine_aud CASCADE;
