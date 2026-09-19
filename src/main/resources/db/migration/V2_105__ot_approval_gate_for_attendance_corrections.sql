-- ====================================================================================
-- OT approval gate for attendance corrections
--
-- Before this change, an attendance correction that carried overtime wrote
-- emp_attend_daily_summary.overtime_mins directly, and the overtime payout engine
-- (EmpOvertimeCalculation) reads that column. That made an attendance admin's edit a
-- payable OT entry with nobody from the overtime chain ever seeing it, while the
-- Overtime Approvals queue (emp_overtime) had no bearing on pay at all.
--
-- Corrections now raise a PENDING emp_overtime row instead, and only an approval there
-- writes the minutes back onto the daily summary. These two columns record where an
-- emp_overtime row came from and which staging record raised it.
-- ====================================================================================

ALTER TABLE emp_overtime
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'EMPLOYEE_REQUEST';

ALTER TABLE emp_overtime
    ADD COLUMN IF NOT EXISTS decide_id BIGINT;

COMMENT ON COLUMN emp_overtime.source IS
    'EMPLOYEE_REQUEST = raised by the employee via Apply Overtime; ATTENDANCE_CORRECTION = raised by the attendance correction (decide) page.';

COMMENT ON COLUMN emp_overtime.decide_id IS
    'emp_attend_decide_staging.decide_id that raised this row. Only set when source = ATTENDANCE_CORRECTION.';

-- One correction-sourced OT request per employee per day. A single day can carry several
-- staging flags (e.g. LATE_IN and OT_ABOVE_THRESHOLD), and each one is approved separately;
-- without this they would each raise their own request and the day would be paid twice.
CREATE UNIQUE INDEX IF NOT EXISTS uk_ot_correction_emp_date
    ON emp_overtime (emp_no, overtime_date)
    WHERE source = 'ATTENDANCE_CORRECTION';

CREATE INDEX IF NOT EXISTS idx_ot_source ON emp_overtime (source);
CREATE INDEX IF NOT EXISTS idx_ot_decide ON emp_overtime (decide_id);
