-- Hibernate Envers Audit Tables
-- These tables store the revision history for audited entities

-- REVINFO: Stores revision metadata
CREATE TABLE IF NOT EXISTS revinfo (
    rev INTEGER PRIMARY KEY,
    revtstmp BIGINT NOT NULL,
    username VARCHAR(100),
    ip_address VARCHAR(45)
);

-- Create sequence for revision numbers
CREATE SEQUENCE IF NOT EXISTS revinfo_seq START WITH 1 INCREMENT BY 50;

-- EMP_MASTER_AUD: Audit table for employee master
CREATE TABLE IF NOT EXISTS emp_master_aud (
    emp_no VARCHAR(10) NOT NULL,
    rev INTEGER NOT NULL,
    revtype SMALLINT,
    emp_name VARCHAR(100),
    photo TEXT,
    gender VARCHAR(20),
    dob DATE,
    marital_status VARCHAR(20),
    father_name VARCHAR(100),
    mother_name VARCHAR(100),
    nationality_fk INTEGER,
    native_state_fk INTEGER,
    mother_tongue_fk INTEGER,
    PRIMARY KEY (emp_no, rev),
    FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

-- EMP_JOB_DETAIL_AUD: Audit table for job details
CREATE TABLE IF NOT EXISTS emp_job_detail_aud (
    id INTEGER NOT NULL,
    rev INTEGER NOT NULL,
    revtype SMALLINT,
    emp_no VARCHAR(10),
    branch_id INTEGER,
    date_of_joining DATE,
    category_fk INTEGER,
    division_fk INTEGER,
    department_fk INTEGER,
    designation_fk INTEGER,
    reports_no VARCHAR(10),
    week_off_day VARCHAR(20),
    ctc NUMERIC(15, 2),
    basic_salary NUMERIC(15, 2),
    PRIMARY KEY (id, rev),
    FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

-- Indexes for efficient audit queries
CREATE INDEX IF NOT EXISTS idx_emp_master_aud_rev ON emp_master_aud(rev);
CREATE INDEX IF NOT EXISTS idx_emp_master_aud_emp ON emp_master_aud(emp_no);
CREATE INDEX IF NOT EXISTS idx_emp_job_detail_aud_rev ON emp_job_detail_aud(rev);
CREATE INDEX IF NOT EXISTS idx_emp_job_detail_aud_emp ON emp_job_detail_aud(emp_no);
CREATE INDEX IF NOT EXISTS idx_revinfo_tstmp ON revinfo(revtstmp);
CREATE INDEX IF NOT EXISTS idx_revinfo_user ON revinfo(username);

