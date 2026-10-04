-- ════════════════════════════════════════════════════════════════════════════════════════════
--  master_salary_category.ot_eligible: whether a salary category earns overtime
--
--  Overtime is paid to workers only. Nothing recorded that, so the engine gave everyone
--  overtime from their punches: in September 2026 the 70 Staff employees carried 1,973 hours
--  (₹2,43,639 calculated) and the 6 Trainees 98 hours, and 673 of their overtime flags sat in
--  Attendance Correction waiting for somebody to reject them one by one.
--
--  The switch lives on the category so HR can change it from Salary Category without a
--  release. It governs overtime on working days only: weekly-off and holiday work, and the
--  holiday-worked premium, are unchanged. The engine applies it from
--  app.attendance.overtime-by-category.effective-from (2026-09-01), so earlier months keep
--  being recomputed as they were paid.
-- ════════════════════════════════════════════════════════════════════════════════════════════

ALTER TABLE master_salary_category
    ADD COLUMN IF NOT EXISTS ot_eligible BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE master_salary_category
   SET ot_eligible = FALSE
 WHERE LOWER(TRIM(category_name)) IN ('staff', 'trainee');
