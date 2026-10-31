package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Per-employee salary report for one pay month.
 *
 * <p>Rows come from published payslips; employees who have no payslip yet but are in an unpublished
 * payroll run appear as {@code draft} rows, and {@link #hasDraft} tells every renderer to mark the
 * report as a sample.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryReportResponse {

    private String payMonth;
    private String payMonthLabel;
    private String companyName;
    private boolean hasDraft;
    private List<Row> rows;
    private Row total;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String empNo;
        private String empName;
        private String category;
        /**
         * Contracted wage from the salary assignment in force for the pay month: the per-day rate for
         * workers, the monthly salary for staff. Null when the employee has no assignment.
         */
        private BigDecimal wages;
        /** "day" or "month" - what {@link #wages} is per. */
        private String wageBasis;
        private BigDecimal days;
        private BigDecimal holidayWorked;
        private BigDecimal lop;
        /** Holidays in the month (paid), as recorded on the payslip. */
        private BigDecimal holiday;
        private BigDecimal basic;
        private BigDecimal da;
        private BigDecimal hra;
        private BigDecimal specialInc;
        private BigDecimal wa;
        private BigDecimal grossPay;
        private BigDecimal otherInc;
        private BigDecimal dedn;
        private BigDecimal pf;
        private BigDecimal esi;
        private BigDecimal netPay;
        /** True when the figures come from an unpublished payroll run (a sample, not a payslip). */
        private boolean draft;
    }
}
