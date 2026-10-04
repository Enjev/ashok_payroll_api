-- PF and ESI eligibility used to be a plain yes/no on emp_benefit_detail, so an employee who becomes
-- eligible part-way through a month (for example from the 18th) was treated as eligible - or not - for
-- the whole month. These optional dates let payroll deduct only for the days the employee was covered.
--
-- Meaning: when is_pf (is_esi) is true, the employee is covered on the days from pf_effective_from
-- (esi_effective_from) to pf_effective_to (esi_effective_to), inclusive. An empty date means no limit
-- on that side, so every existing row keeps its current meaning (covered for the whole period).
ALTER TABLE emp_benefit_detail ADD COLUMN IF NOT EXISTS pf_effective_from  DATE;
ALTER TABLE emp_benefit_detail ADD COLUMN IF NOT EXISTS pf_effective_to    DATE;
ALTER TABLE emp_benefit_detail ADD COLUMN IF NOT EXISTS esi_effective_from DATE;
ALTER TABLE emp_benefit_detail ADD COLUMN IF NOT EXISTS esi_effective_to   DATE;
