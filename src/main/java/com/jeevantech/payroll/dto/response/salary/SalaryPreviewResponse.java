package com.jeevantech.payroll.dto.response.salary;


import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class SalaryPreviewResponse {
    private String key;
    private String empNo;
    private String empName;
    private String department;
    
    private Integer totalDays;
    private BigDecimal paidDays;
    private BigDecimal lopDays;
    private BigDecimal overtimeHours;
    private List<LopDetail> lopDetails;
    
    private BigDecimal grossSalary;
    private BigDecimal deductions;
    private BigDecimal netSalary;
    
    private Breakdown breakdown;

    /**
     * TRUE when this preview was computed from DRAFT (non-finalized) attendance.
     *
     * <p>A production payroll run is hard-blocked until attendance is finalized, so this can only be
     * true for a preview. The UI must label such a preview clearly — the figures are indicative and
     * not payable.</p>
     */
    private Boolean draftAttendance;

    /**
     * TRUE when this employee could NOT be calculated.
     *
     * <p>A skipped employee still gets a row, carrying {@link #skipReason}. Silently returning
     * fewer rows than were selected leaves the user guessing which ones vanished and why — and one
     * bad record must never fail the whole preview.</p>
     */
    private Boolean skipped;

    /** Why this employee was skipped, in words a user can act on. */
    private String skipReason;
    
    @Data
    @Builder
    public static class LopDetail {
        private String date;
        private String reason;
    }
    
    @Data
    @Builder
    public static class Breakdown {
        private BigDecimal basic;
        private BigDecimal hra;
        private BigDecimal specialAllowance;
        private BigDecimal pfEmployee;
        private BigDecimal esiEmployee;
        private BigDecimal pfEmployer;
        private BigDecimal esiEmployer;
        private BigDecimal overtimePay;
        private BigDecimal lopDeduction;
        private BigDecimal customAllowances;
        private BigDecimal customDeductions;
        private java.util.Map<String, BigDecimal> dynamicEarnings;

        // ═════════════════════════════════════════════════════════════════════
        //  Day split and statutory detail — what the business sheet leads with
        // ═════════════════════════════════════════════════════════════════════

        /** W — worked days (PRESENT + ON_DUTY; half-day = 0.5). Paid 1x. */
        private BigDecimal workedDays;
        /** O — week-off days. Paid 1x for MONTHLY; always zero for DAILY. */
        private BigDecimal weekOffDays;
        /** H — holidays not worked. Paid 1x. */
        private BigDecimal holidayDays;
        /** H_dw — holidays WORKED. Paid 2x (double wages). */
        private BigDecimal holidayWorkedDays;
        /** L — approved paid leave (EL / CL). Paid 1x. */
        private BigDecimal paidLeaveDays;
        /** A — absent / LOP. Paid 0x. Derived as the residual of the calendar. */
        private BigDecimal absentDays;
        /** D — the proration denominator. Zero for DAILY. */
        private Integer denominatorDays;
        /** P — paid-day WEIGHT. A worked holiday contributes 2.0, so this is not a plain count. */
        private BigDecimal paidWeight;
        /** f — proration factor. May exceed 1.0 when holiday-work premiums apply. */
        private BigDecimal prorationFactor;

        /** The figure PF 12% was actually applied to, after the flat ceiling cap. */
        private BigDecimal pfBase;
        /** The figure ESI 0.75% was applied to. Includes the incentive; excludes washing allowance. */
        private BigDecimal esiBase;
        /** Employer EPS 8.33%. */
        private BigDecimal pfEps;
        /** Employer EPF 3.67%, derived as (12% - EPS) so the two halves reconcile with EPFO. */
        private BigDecimal pfEpf;
        /** EDLI — company cost, never deducted from the employee. */
        private BigDecimal pfEdli;
        /** EPF admin + EDLI admin — company cost, never deducted. */
        private BigDecimal pfAdmin;

        private String salaryType;
        private String calculationType;

        /** Why a cap bit, why a deduction is zero, why the factor exceeds 1.0. */
        private String computationNotes;
    }
}
