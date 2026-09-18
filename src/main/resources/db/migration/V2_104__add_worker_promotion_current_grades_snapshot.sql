-- V2_104 — Snapshot of the worker's additional (multiskill) current work grades on promotion requests

CREATE TABLE IF NOT EXISTS emp_worker_promotion_current_grades (
    promotion_id BIGINT NOT NULL REFERENCES emp_worker_grade_promotion(id) ON DELETE CASCADE,
    work_grade_id INT NOT NULL REFERENCES master_work_grade(work_grade_id),
    PRIMARY KEY (promotion_id, work_grade_id)
);
