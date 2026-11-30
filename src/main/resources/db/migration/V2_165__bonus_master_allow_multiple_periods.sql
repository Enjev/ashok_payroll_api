-- Bonus Master was unique per (branch, salary category), so a second bonus year (e.g. 2026-10 to
-- 2027-09) could never be added: the page answered "already exists". A branch/category now has one
-- row per bonus period; overlapping periods are rejected by the service.
ALTER TABLE bonus_master DROP CONSTRAINT IF EXISTS uk_bonus_master_branch_category;
ALTER TABLE bonus_master
    ADD CONSTRAINT uk_bonus_master_branch_category_period UNIQUE (branch_id, salary_category_id, from_month);
