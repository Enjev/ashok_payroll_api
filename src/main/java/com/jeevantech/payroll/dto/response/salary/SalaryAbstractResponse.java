package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * <h1>Salary abstract — what the whole month cost the company, grouped</h1>
 *
 * <p>One row per group (division / designation / salary category) for a single pay month, plus a
 * grand-total row. The columns are the business's own abstract, in its own order:</p>
 *
 * <pre>
 *   Basic, DA, HRA, WA, SI  -> Gross Salary
 *   Attendance Incentive, PF, ESI, Mess, Bus, Advance, Other Incentive, Other Dedn
 *   -> Net Paid
 *   ESI (employer), PF (employer) -> Cost To Company
 * </pre>
 *
 * <h2>Gross Salary is NOT the payslip gross</h2>
 *
 * <p>{@code emp_payslip.gross_earnings} includes incentives. The abstract's Gross Salary is the
 * salary components only (Basic + DA + HRA + WA + SI); incentives are shown after it, and Cost To
 * Company adds them back. So Gross Salary + Attendance Incentive + Other Incentive reconciles to the
 * payslip gross, and {@link #hasLineTotalMismatch} warns when it does not.</p>
 *
 * <h2>Two things that look like bugs and are not</h2>
 *
 * <p><b>1. Gross minus deductions does NOT equal {@code netPaid}.</b> Net pay is rounded to the nearest
 * whole rupee once, at the end of the calculation, while gross and deductions are carried at two
 * decimals. Do not "fix" it: forcing a reconcile would change what employees are paid.</p>
 *
 * <p><b>2. Component sums can differ from the payslip gross by a few paise.</b> Each line is stored
 * rounded to two decimals; gross was computed from unrounded values. {@link #hasLineTotalMismatch}
 * allows for that drift and fires only when a component line is genuinely missing or wrong.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAbstractResponse {

    /** The month this abstract covers, as {@code yyyy-MM}. */
    private String payMonth;

    /** Human-readable month, e.g. "August-2026". */
    private String payMonthLabel;

    /** Which dimension the rows are grouped by: DIVISION, DESIGNATION or CATEGORY. */
    private String groupBy;

    private String companyName;

    private List<Row> rows;

    /** Same shape as a row, summed across every group. */
    private Row grandTotal;

    /**
     * True when at least one group's salary and incentive columns differ from its payslip gross by
     * MORE than component rounding can account for. Ordinary paise-level drift does not set this.
     */
    private boolean hasLineTotalMismatch;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {

        /** Division / designation / category name, or "Unassigned". */
        private String groupName;

        /** How many employees were paid in this group: the "No. of Persons" column. */
        private long employeeCount;

        // ── Salary components ─────────────────────────────────────────────────────────────────
        private BigDecimal basic;
        private BigDecimal da;
        private BigDecimal hra;
        private BigDecimal wa;
        private BigDecimal si;

        /** Basic + DA + HRA + WA + SI. Excludes incentives; see the class javadoc. */
        private BigDecimal grossSalary;

        // ── Incentives ────────────────────────────────────────────────────────────────────────
        private BigDecimal attendanceIncentive;

        /** Every other earning line that is not one of the salary components or attendance incentive. */
        private BigDecimal otherIncentive;

        // ── Employee-side deductions ──────────────────────────────────────────────────────────
        private BigDecimal pfEmployee;
        private BigDecimal esiEmployee;
        private BigDecimal mess;
        private BigDecimal bus;
        private BigDecimal advance;

        /** Every other deduction line except PF and ESI. */
        private BigDecimal otherDedn;

        /** What actually reached employees' bank accounts. */
        private BigDecimal netPaid;

        // ── Employer-side (NOT deducted from the employee; extra cost) ────────────────────────
        private BigDecimal esiEmployer;

        /**
         * The bare 12% employer share: EPF (3.67%) + EPS (8.33%). Not {@code emp_payslip.pf_employer},
         * which also contains EDLI and admin (about 13%).
         */
        private BigDecimal pfEmployer;

        /**
         * Gross Salary + Attendance Incentive + Other Incentive + PF (employer) + ESI (employer).
         * Employee PF/ESI are not added (already inside gross). EDLI and PF admin are excluded.
         */
        private BigDecimal costToCompany;

        /** Payslip gross (includes incentives) — used only for the reconciliation check. */
        @com.fasterxml.jackson.annotation.JsonIgnore
        private BigDecimal payslipGross;
    }
}
