-- Set up reporting relationship: john.employee reports to sara.hr
-- This enables sara.hr to approve john.employee's permission requests

-- 1. Ensure john.employee has job details with sara.hr as reporting officer
INSERT INTO emp_job_detail (emp_no, date_of_joining, reports_no, created_by)
VALUES ('EMP001', '2024-01-01', 'EMP002', 'System')
ON CONFLICT (emp_no) DO UPDATE
SET reports_no = 'EMP002',
    updated_by = 'System',
    updated_date_time = CURRENT_TIMESTAMP;

-- 2. Update any existing PENDING permissions for john.employee to have sara.hr as approver
UPDATE emp_permission
SET approver_emp_no = 'EMP002'
WHERE emp_no = 'EMP001' AND status = 'PENDING' AND approver_emp_no IS NULL;
