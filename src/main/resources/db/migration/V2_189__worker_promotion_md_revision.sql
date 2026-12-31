-- V2_189 — Keep what was proposed when the MD changes a worker promotion at final approval
--
-- At level 4 the MD may change the proposed grade and the Multiskill increment. The proposed_*
-- columns then hold the MD's figures (they are what gets applied), so what the supervisor proposed
-- and levels 1-3 signed is kept here. All NULL means the MD approved the request as proposed.

ALTER TABLE emp_worker_grade_promotion
    ADD COLUMN IF NOT EXISTS original_grade_id     INT REFERENCES master_work_grade(work_grade_id),
    ADD COLUMN IF NOT EXISTS original_increment    NUMERIC(15, 2),
    ADD COLUMN IF NOT EXISTS original_total_salary NUMERIC(15, 2);

COMMENT ON COLUMN emp_worker_grade_promotion.original_grade_id IS
    'Grade proposed before the MD changed the request at final approval. NULL when the MD changed nothing.';
