-- Older saves inserted a new, empty bank row (no account number) on every save, so some employees
-- carry a pile of them. Remove those rows without ever removing an employee's last account entry:
--   1. Employee has at least one row WITH an account number -> delete all their number-less rows.
--   2. Employee has only number-less rows -> keep one (the one with a holder name, then the primary,
--      then the lowest id) and delete the rest.
-- Then make sure every employee still has exactly one primary account.

-- 1. number-less rows next to a real account
DELETE FROM emp_bank_detail b
WHERE (b.ac_no IS NULL OR btrim(b.ac_no) = '')
  AND EXISTS (
      SELECT 1 FROM emp_bank_detail o
      WHERE o.emp_no = b.emp_no AND o.ac_no IS NOT NULL AND btrim(o.ac_no) <> ''
  );

-- 2. employees left with several number-less rows: keep the most useful one
DELETE FROM emp_bank_detail b
USING (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY emp_no
               ORDER BY (name_in_bank IS NULL OR btrim(name_in_bank) = ''),
                        (is_primary IS NOT TRUE),
                        id
           ) AS rn
    FROM emp_bank_detail
    WHERE ac_no IS NULL OR btrim(ac_no) = ''
) r
WHERE b.id = r.id
  AND r.rn > 1
  AND NOT EXISTS (   -- only when no numbered row exists (step 1 already handled those)
      SELECT 1 FROM emp_bank_detail o
      WHERE o.emp_no = b.emp_no AND o.ac_no IS NOT NULL AND btrim(o.ac_no) <> ''
  );

-- 3. an employee whose primary row was removed gets one again (Operative first, then lowest id)
UPDATE emp_bank_detail b
SET is_primary = TRUE
FROM (
    SELECT DISTINCT ON (emp_no) id
    FROM emp_bank_detail e
    WHERE NOT EXISTS (SELECT 1 FROM emp_bank_detail p WHERE p.emp_no = e.emp_no AND p.is_primary = TRUE)
    ORDER BY emp_no, (status = 'In-operative'), id
) pick
WHERE b.id = pick.id;
