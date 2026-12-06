-- Members aged 58 or over take no part in the pension scheme: the employer's whole 12% is EPF and EPS is 0.
-- Payroll now does this when it calculates; this fixes the September, October and November 2026 payroll
-- that was already run. The employee deduction, the PF base and the employer total (pf_employer) do not
-- change: only the split moves, so EPF becomes the old EPF + EPS and EPS becomes 0.
--
-- Age rule (the same as the calculation): 58th birthday on or before the first day of the pay month.
-- Idempotent: a row already at pf_eps = 0 is not touched, so running it twice changes nothing more.

UPDATE emp_payslip p
SET pf_epf = COALESCE(p.pf_epf, 0) + p.pf_eps,
    pf_eps = 0
FROM emp_master e
WHERE e.emp_no = p.emp_no
  AND p.pay_month IN ('2026-09', '2026-10', '2026-11')
  AND p.pf_eps > 0
  AND e.dob IS NOT NULL
  AND e.dob + INTERVAL '58 years' <= to_date(p.pay_month || '-01', 'YYYY-MM-DD');

UPDATE payroll_run_entry en
SET pf_epf = COALESCE(en.pf_epf, 0) + en.pf_eps,
    pf_eps = 0
FROM payroll_run r, emp_master e
WHERE r.id = en.run_id
  AND e.emp_no = en.emp_no
  AND r.pay_month IN ('2026-09', '2026-10', '2026-11')
  AND en.pf_eps > 0
  AND e.dob IS NOT NULL
  AND e.dob + INTERVAL '58 years' <= to_date(r.pay_month || '-01', 'YYYY-MM-DD');
