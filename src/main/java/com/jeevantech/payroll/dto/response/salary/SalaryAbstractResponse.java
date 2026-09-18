package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * <h1>Salary abstract — what the whole month cost the company, grouped</h1>
 *
 * <p>One row per group (department / division / branch / salary category) for a single pay month,
 * plus a grand-total row. This is the report management reads to answer "what is our monthly wage
 * bill, and where is it going".</p>
 *
 * <h2>Why the component columns are a Map and not fixed fields</h2>
 *
 * <p>The business's own abstract has fixed columns — Basic, D.A., HRA, W.A., incentives. Those are
 * not schema: they are {@code master_variable} rows, i.e. configuration the company can change
 * without a code release. Hard-coding them as DTO fields would mean a newly configured allowance
 * silently vanishing from the abstract while still being paid — the report would under-state the
 * wage bill and nobody would see why.</p>
 *
 * <p>So the components arrive as ordered maps keyed by component name, and
 * {@link #earningColumns} / {@link #deductionColumns} tell the caller which columns exist this
 * month, in a stable order. The renderer draws whatever it is given.</p>
 *
 * <h2>Two things that look like bugs and are not</h2>
 *
 * <p><b>1. {@code gross - totalDeductions} does NOT equal {@code netPaid}.</b> Do not "fix" this.
 * Net pay is rounded to the nearest whole rupee ONCE, at the end of the calculation, while gross
 * and deductions are carried at two decimals. So net legitimately differs from
 * gross-minus-deductions by up to 50 paise per employee, and by more once summed across a group.
 * Forcing them to reconcile would mean either un-rounding net — changing what employees are
 * actually paid — or rounding gross, which would break the statutory PF/ESI bases derived from it.
 *
 * <p><b>2. {@link #earningsLineTotal} can differ slightly from {@link #gross}.</b> The component
 * sums come from {@code emp_payslip_line}, where each component is stored rounded to two decimals,
 * while {@code gross} on {@code emp_payslip} was computed from the unrounded values. Summing N
 * pre-rounded components therefore drifts from the gross by a few paise. Both figures are exposed
 * rather than one being silently presented as the other.
 *
 * <p>{@link SalaryAbstractResponse#hasLineTotalMismatch} allows for that storage-rounding drift and
 * fires only when the gap is larger than rounding can explain — i.e. when a component line is
 * genuinely missing or wrong. A warning that fired on every report would be ignored on the one
 * report where it mattered.</p>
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

    /** Which dimension the rows are grouped by — DEPARTMENT, DIVISION, BRANCH, CATEGORY. */
    private String groupBy;

    private String companyName;

    /** Earning component names present this month, in display order. */
    private List<String> earningColumns;

    /** Deduction component names present this month, in display order. */
    private List<String> deductionColumns;

    private List<Row> rows;

    /** Same shape as a row, summed across every group. */
    private Row grandTotal;

    /**
     * True when at least one group's line-derived earnings differ from its payslip gross by MORE
     * than component rounding can account for. Surfaced so the UI can warn rather than presenting a
     * silently inconsistent report. Ordinary paise-level rounding drift does not set this.
     */
    private boolean hasLineTotalMismatch;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {

        /** Department / division / branch / category name, or "Unassigned". */
        private String groupName;

        /** How many employees were paid in this group — the "No. of Persons" column. */
        private long employeeCount;

        /** Component name → summed amount, for earnings. Keys match {@code earningColumns}. */
        private Map<String, BigDecimal> earnings;

        /** Component name → summed amount, for deductions. Keys match {@code deductionColumns}. */
        private Map<String, BigDecimal> deductions;

        /** Gross as recorded on the payslip headers. */
        private BigDecimal gross;

        /**
         * Gross as summed from the payslip LINES. Close to {@link #gross} but not necessarily
         * identical — see the class javadoc, point 2, before treating a small gap as a bug.
         */
        private BigDecimal earningsLineTotal;

        private BigDecimal totalDeductions;

        /** What actually reached employees' bank accounts. */
        private BigDecimal netPaid;

        // ── Employee-side statutory (already inside totalDeductions) ──────────────────────────
        private BigDecimal pfEmployee;
        private BigDecimal esiEmployee;

        // ── Employer-side statutory (NOT deducted from the employee; extra cost) ──────────────
        private BigDecimal pfEmployer;
        private BigDecimal esiEmployer;
        private BigDecimal pfEdli;
        private BigDecimal pfAdmin;

        /**
         * What the group truly costs the company: {@code gross + pfEmployer + esiEmployer}.
         *
         * <p>Employee PF and ESI are NOT added — they are part of the employee's own gross. The
         * company already paid them; it just routed them to EPFO/ESIC instead of the bank account.
         *
         * <p><b>{@link #pfEdli} and {@link #pfAdmin} are NOT added either, and adding them is a
         * bug.</b> {@link #pfEmployer} comes from {@code emp_payslip.pf_employer}, which stores the
         * engine's {@code pfEmployerCost} — already {@code total12 + EDLI + admin} (13.00% with the
         * reference percentages), not the bare 12%. EDLI and admin are exposed separately as a
         * BREAKDOWN of that figure. An earlier version added them on top and overstated employee
         * 10063's August 2026 cost by exactly twice the EDLI-plus-admin amount.</p>
         */
        private BigDecimal costToCompany;
    }
}
