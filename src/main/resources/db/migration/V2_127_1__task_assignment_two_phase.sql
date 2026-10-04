-- V2_127_1 â€” Task assignment becomes two-phase, like machine assignment:
--   start    (shift/task begins): date, tasks, machines, estimated hours, start time, team
--   complete (task ends)        : end time, worked hours, team rating, remarks, member ratings
-- status is STARTED until it is completed, then COMPLETED.

ALTER TABLE emp_task_assignment ALTER COLUMN end_time DROP NOT NULL;
ALTER TABLE emp_task_assignment ALTER COLUMN worked_hours DROP NOT NULL;
ALTER TABLE emp_task_assignment ALTER COLUMN status SET DEFAULT 'STARTED';

-- Anything saved by the one-step version already had an end time, i.e. it is complete.
UPDATE emp_task_assignment SET status = 'COMPLETED' WHERE status = 'ACTIVE';
