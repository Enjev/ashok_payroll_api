-- Create reporting manager table
CREATE TABLE emp_reporting_manager (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(50) NOT NULL REFERENCES emp_master(emp_no),
    manager_emp_no VARCHAR(50) NOT NULL REFERENCES emp_master(emp_no),
    priority INTEGER NOT NULL,
    created_by VARCHAR(50),
    created_date_time TIMESTAMP,
    updated_by VARCHAR(50),
    updated_date_time TIMESTAMP,
    CONSTRAINT uk_emp_manager UNIQUE (emp_no, manager_emp_no)
);

-- Create audit table for Envers
CREATE TABLE emp_reporting_manager_aud (
    id BIGINT NOT NULL,
    rev INTEGER NOT NULL,
    revtype TINYINT,
    emp_no VARCHAR(50),
    manager_emp_no VARCHAR(50),
    priority INTEGER,
    PRIMARY KEY (id, rev),
    FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

-- Migrate existing data from emp_job_detail
INSERT INTO emp_reporting_manager (emp_no, manager_emp_no, priority, created_by, created_date_time)
SELECT emp_no, reports_no, 1, 'SYSTEM', now() 
FROM emp_job_detail 
WHERE reports_no IS NOT NULL;

-- Remove columns from emp_job_detail
ALTER TABLE emp_job_detail DROP COLUMN reports_no;

-- Remove columns from audit table
ALTER TABLE emp_job_detail_aud DROP COLUMN reports_no;

-- Update indexes
DROP INDEX IF EXISTS idx_job_detail_reports_to;

CREATE INDEX idx_emp_reporting_emp_no ON emp_reporting_manager(emp_no);
CREATE INDEX idx_emp_reporting_manager_no ON emp_reporting_manager(manager_emp_no);
