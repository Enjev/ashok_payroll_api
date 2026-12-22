-- Tasks belong to a division and department. Existing tasks stay NULL until HR assigns them
-- (a NULL task is offered for every division/department when starting work).
ALTER TABLE master_task ADD COLUMN division_id   BIGINT;
ALTER TABLE master_task ADD COLUMN department_id BIGINT;
ALTER TABLE master_task ADD CONSTRAINT fk_master_task_div  FOREIGN KEY (division_id)   REFERENCES master_common_lookup (lookup_id);
ALTER TABLE master_task ADD CONSTRAINT fk_master_task_dept FOREIGN KEY (department_id) REFERENCES master_common_lookup (lookup_id);
CREATE INDEX idx_master_task_div_dept ON master_task (division_id, department_id);
