ALTER TABLE emp_machine_assignment ADD COLUMN work_grade_id INTEGER;
ALTER TABLE emp_machine_assignment ADD CONSTRAINT fk_ema_work_grade FOREIGN KEY (work_grade_id) REFERENCES master_work_grade(work_grade_id);
