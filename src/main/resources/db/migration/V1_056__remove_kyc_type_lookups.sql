DELETE FROM master_common_lookup WHERE category_code = 'KYC_TYPE';

-- Optional: If we wanted to merge them into KYC, we would do UPDATEs, but user asked to remove.
-- DELETE verifies removal.
