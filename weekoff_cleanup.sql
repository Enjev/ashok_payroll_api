-- 1. Remove the old Flyway records for the scripts I just deleted
-- (This prevents the "Missing Migration" errors on startup)
DELETE FROM flyway_schema_history 
WHERE version IN ('2.036', '2.037', '2.038');

-- 2. Delete ALL duplicates, comma-separated combinations, or misspelled Week-Off values
DELETE FROM master_common_lookup 
WHERE category_code = 'WEEK_OFF' 
AND lookup_value NOT IN ('SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY');

-- 3. Safely insert all 7 individual days of the week, in case any are missing
INSERT INTO master_common_lookup (category_code, lookup_value, is_active)
SELECT 'WEEK_OFF', v, true
FROM (VALUES 
    ('SUNDAY'), 
    ('MONDAY'), 
    ('TUESDAY'), 
    ('WEDNESDAY'), 
    ('THURSDAY'), 
    ('FRIDAY'), 
    ('SATURDAY')
) AS t(v)
WHERE NOT EXISTS (
    SELECT 1 FROM master_common_lookup 
    WHERE category_code = 'WEEK_OFF' AND lookup_value = t.v
);
