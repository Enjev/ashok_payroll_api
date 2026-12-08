-- Travel assignments become dated periods: one row per "travelled from .. till" stretch,
-- so an employee who stops and rejoins the bus keeps the full history.
ALTER TABLE emp_travel_deduction_assignment DROP CONSTRAINT IF EXISTS uk_emp_travel_deduction;

-- Still only one open (no till date) active period per employee per rule.
CREATE UNIQUE INDEX IF NOT EXISTS uk_emp_travel_open_period
    ON emp_travel_deduction_assignment (travel_deduction_id, emp_no)
    WHERE effective_to IS NULL AND status = 'ACTIVE';
