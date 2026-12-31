-- Extra raised automatically for task and machine work beyond shift hours (emp_overtime.source
-- = 'WORK_MANAGEMENT'): one request per employee per day, updated as the recorded work changes.
CREATE UNIQUE INDEX IF NOT EXISTS uk_ot_work_emp_date
    ON emp_overtime (emp_no, overtime_date)
    WHERE source = 'WORK_MANAGEMENT';

COMMENT ON COLUMN emp_overtime.source IS
    'EMPLOYEE_REQUEST = raised by the employee via Apply Overtime; ATTENDANCE_CORRECTION = raised by the attendance correction (decide) page; WORK_MANAGEMENT = raised for task and machine work beyond shift hours.';
