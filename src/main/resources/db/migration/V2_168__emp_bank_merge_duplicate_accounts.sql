-- Merge bank rows that carry the SAME account number for the same employee (V2_167 handled the rows
-- with no number). One row survives per account: the one with a passbook image, then the primary,
-- then the lowest id. The survivor inherits a passbook image and the primary flag from the rows it
-- replaces, so nothing the employee had on file is lost.

-- 1. rank every row inside its (employee, trimmed account number) group
CREATE TEMP TABLE _bank_rank ON COMMIT DROP AS
SELECT id, emp_no, btrim(ac_no) AS ac,
       ROW_NUMBER() OVER (
           PARTITION BY emp_no, btrim(ac_no)
           ORDER BY (passbook_image IS NULL OR btrim(passbook_image) = ''),
                    (is_primary IS NOT TRUE),
                    id
       ) AS rn
FROM emp_bank_detail
WHERE ac_no IS NOT NULL AND btrim(ac_no) <> '';

-- 2. survivors inherit the passbook image and primary flag held by the rows being dropped
UPDATE emp_bank_detail s
SET passbook_image = COALESCE(NULLIF(btrim(s.passbook_image), ''), d.passbook_image),
    is_primary     = (s.is_primary IS TRUE) OR d.any_primary,
    ac_no          = btrim(s.ac_no)
FROM _bank_rank r
JOIN (
    SELECT k.emp_no, k.ac,
           MAX(e.passbook_image) FILTER (WHERE e.passbook_image IS NOT NULL AND btrim(e.passbook_image) <> '') AS passbook_image,
           BOOL_OR(e.is_primary IS TRUE) AS any_primary
    FROM _bank_rank k JOIN emp_bank_detail e ON e.id = k.id
    GROUP BY k.emp_no, k.ac
) d ON d.emp_no = r.emp_no AND d.ac = r.ac
WHERE s.id = r.id AND r.rn = 1;

-- 3. drop the duplicates
DELETE FROM emp_bank_detail b
USING _bank_rank r
WHERE b.id = r.id AND r.rn > 1;

-- 4. exactly one primary per employee again (merging can leave two, e.g. when two different
--    accounts were both flagged primary): keep Operative first, then most recently updated
WITH ranked AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY emp_no
                              ORDER BY (status = 'In-operative'), updated_date_time DESC NULLS LAST, id) AS rn
    FROM emp_bank_detail
    WHERE is_primary = TRUE
)
UPDATE emp_bank_detail b SET is_primary = FALSE
FROM ranked r WHERE b.id = r.id AND r.rn > 1;

UPDATE emp_bank_detail b
SET is_primary = TRUE
FROM (
    SELECT DISTINCT ON (emp_no) id
    FROM emp_bank_detail e
    WHERE NOT EXISTS (SELECT 1 FROM emp_bank_detail p WHERE p.emp_no = e.emp_no AND p.is_primary = TRUE)
    ORDER BY emp_no, (status = 'In-operative'), id
) pick
WHERE b.id = pick.id;
