-- Existing salary category components were entered on screens that labelled the value
-- "Percentage (%)" but never stored a value type, so the type is NULL. The payroll fallback reads
-- a NULL type as a flat rupee amount, which pays 40 for a 40% component.
--
-- Product decision: treat every legacy (NULL) component as PERCENTAGE of basic.
-- Checked against the live copy before writing this: every category's components sum to exactly 100
-- (for example Basic 35 + DA 30 + HRA 25 + WA 5 + SI 5), which is only possible for percentages.
--
-- Idempotent: only rows that still have no type are touched, so a second run changes nothing.
UPDATE master_salary_structure
   SET value_type = 'PERCENTAGE'
 WHERE value_type IS NULL;
