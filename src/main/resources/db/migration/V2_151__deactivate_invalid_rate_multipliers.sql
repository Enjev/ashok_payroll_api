-- O-17: deactivate active rate multiplier rows whose value is not a number in (0, 5].
-- Idempotent: only touches rows that are still active and invalid. Valid rows are never changed.
UPDATE master_rate_multiplier
SET status = 0
WHERE status = 1
  AND CASE
        WHEN trim(multiplier) !~ '^[0-9]+(\.[0-9]+)?\s*[xX]?$' THEN TRUE
        ELSE (regexp_replace(trim(multiplier), '\s*[xX]$', '')::numeric <= 0
              OR regexp_replace(trim(multiplier), '\s*[xX]$', '')::numeric > 5)
      END;
