-- Benefits Norms: who pays what below the minimum limit and above the ceiling limit.
--
-- Until now these rules were hardcoded in the salary engine. Each norm version now carries the
-- Employee % and total Employer % for the "below minimum" and "above ceiling" tiers, and the wage the
-- above-ceiling rates apply to (the ceiling amount or the actual wage).
--
-- Backfill reproduces the engine's behaviour, with one intended change: below the minimum limit the
-- employer now bears BOTH shares (employee 0, employer = employee + employer %), where the engine
-- used to charge nobody.
--   PF  above ceiling: same rates on the ceiling amount (employee %, employer = EPF + EPS %).
--   ESI above ceiling: 0 / 0, nobody pays.

ALTER TABLE master_benefits_norms
    ADD COLUMN below_min_employee_pct   DECIMAL(5,2) NOT NULL DEFAULT 0,
    ADD COLUMN below_min_employer_pct   DECIMAL(5,2) NOT NULL DEFAULT 0,
    ADD COLUMN above_ceiling_employee_pct DECIMAL(5,2) NOT NULL DEFAULT 0,
    ADD COLUMN above_ceiling_employer_pct DECIMAL(5,2) NOT NULL DEFAULT 0,
    ADD COLUMN above_ceiling_base       VARCHAR(10)  NOT NULL DEFAULT 'CEILING';

UPDATE master_benefits_norms
SET below_min_employee_pct = 0,
    below_min_employer_pct = LEAST(100, employee_contribution + employer_contribution + employer_eps),
    above_ceiling_employee_pct = CASE WHEN UPPER(benefit_name) = 'ESI' THEN 0 ELSE employee_contribution END,
    above_ceiling_employer_pct = CASE WHEN UPPER(benefit_name) = 'ESI' THEN 0
                                      ELSE LEAST(100, employer_contribution + employer_eps) END,
    above_ceiling_base = CASE WHEN UPPER(benefit_name) = 'ESI' THEN 'ACTUAL' ELSE 'CEILING' END;
