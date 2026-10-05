-- Task team members become per-person segments: one row = one person's stint on one task.
-- A person can leave a running task (or be moved to another one) and later rejoin, so the old
-- (assignment_id, emp_no) key is replaced by a surrogate id. left_at IS NULL means still active.
-- task_hours is the person's own time on the task, separate from the shift hours snapshot.

ALTER TABLE emp_task_assignment_members DROP CONSTRAINT emp_task_assignment_members_pkey;

ALTER TABLE emp_task_assignment_members ADD COLUMN id BIGSERIAL;
ALTER TABLE emp_task_assignment_members ADD PRIMARY KEY (id);

ALTER TABLE emp_task_assignment_members ADD COLUMN joined_at TIME;
ALTER TABLE emp_task_assignment_members ADD COLUMN left_at   TIME;
ALTER TABLE emp_task_assignment_members ADD COLUMN task_hours NUMERIC(5,2);

-- Existing members worked the whole task: joined at its start, left at its end if completed.
UPDATE emp_task_assignment_members m
SET joined_at  = a.start_time,
    left_at    = CASE WHEN a.status = 'COMPLETED' THEN a.end_time END,
    task_hours = CASE WHEN a.status = 'COMPLETED' THEN a.worked_hours END
FROM emp_task_assignment a
WHERE a.id = m.assignment_id;

ALTER TABLE emp_task_assignment_members ALTER COLUMN joined_at SET NOT NULL;

-- No joined_at < left_at check: a stint can run past midnight, where the leave time is earlier on the clock.

-- Fast lookup of who is currently busy on a task.
CREATE INDEX idx_task_assign_mem_open ON emp_task_assignment_members (emp_no) WHERE left_at IS NULL;
CREATE INDEX idx_task_assign_mem_assignment ON emp_task_assignment_members (assignment_id);
