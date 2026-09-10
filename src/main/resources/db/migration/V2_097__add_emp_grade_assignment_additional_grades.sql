CREATE TABLE IF NOT EXISTS emp_grade_assignment_additional_grades (
    assignment_id BIGINT NOT NULL,
    work_grade_id INTEGER NOT NULL,
    PRIMARY KEY (assignment_id, work_grade_id),
    CONSTRAINT fk_egaag_assignment FOREIGN KEY (assignment_id) REFERENCES emp_grade_assignment(id) ON DELETE CASCADE,
    CONSTRAINT fk_egaag_work_grade FOREIGN KEY (work_grade_id) REFERENCES master_work_grade(work_grade_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS emp_grade_assignment_additional_grades_aud (
    rev INTEGER NOT NULL,
    revtype SMALLINT,
    assignment_id BIGINT NOT NULL,
    work_grade_id INTEGER NOT NULL,
    PRIMARY KEY (rev, assignment_id, work_grade_id),
    CONSTRAINT fk_egaag_aud_rev FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

-- Migrate existing data and drop legacy column if it exists (idempotent via DO block)
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'emp_grade_assignment'
          AND column_name = 'additional_work_grade_id'
    ) THEN
        EXECUTE '
            INSERT INTO emp_grade_assignment_additional_grades (assignment_id, work_grade_id)
            SELECT id, additional_work_grade_id
            FROM emp_grade_assignment
            WHERE additional_work_grade_id IS NOT NULL
              AND NOT EXISTS (
                  SELECT 1 FROM emp_grade_assignment_additional_grades x
                  WHERE x.assignment_id = emp_grade_assignment.id
                    AND x.work_grade_id = emp_grade_assignment.additional_work_grade_id
              )';

        ALTER TABLE emp_grade_assignment DROP COLUMN additional_work_grade_id;
    END IF;
END$$;
