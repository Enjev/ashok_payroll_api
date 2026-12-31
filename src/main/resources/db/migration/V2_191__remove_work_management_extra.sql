-- The automatic extra for work beyond shift hours was removed. Requests it raised are withdrawn so
-- they cannot be approved or counted, and its index (V2_190) is dropped.
UPDATE emp_overtime
SET status = 'WITHDRAWN',
    comments = 'Automatic extra for work beyond shift hours was removed'
WHERE source = 'WORK_MANAGEMENT'
  AND status IN ('PENDING', 'APPROVED');

DROP INDEX IF EXISTS uk_ot_work_emp_date;

COMMENT ON COLUMN emp_overtime.source IS
    'EMPLOYEE_REQUEST = raised by the employee via Apply Overtime; ATTENDANCE_CORRECTION = raised by the attendance correction (decide) page.';
