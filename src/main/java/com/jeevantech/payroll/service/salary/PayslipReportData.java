package com.jeevantech.payroll.service.salary;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything the statutory wage slip prints, already formatted for the template.
 *
 * <p>Models the reference document supplied by the business: a Tamil Nadu <b>Wage Slip with
 * Form 25-B</b>, also serving as <b>Form No. VI (Rule 7(1))</b> and <b>Form No. 15 (Rules 87 &amp;
 * 88)</b>. The template does no arithmetic and no lookups — everything it needs arrives here, so the
 * layout can be changed without touching any calculation.</p>
 *
 * <p>Deliberately a flat view model rather than the entities: a payslip is an immutable historical
 * record, and it must render identically years later even if the employee's master data has since
 * changed. Every value is copied from the {@code emp_payslip} snapshot where one exists.</p>
 */
@Getter
@Builder
public class PayslipReportData {

    // ── header ───────────────────────────────────────────────────────────────
    private final String companyName;
    /** Printed top-right on the reference slip, e.g. "NKL00898". */
    private final String employeeCode;
    /** e.g. "July-2026" — the month the wages relate to. */
    private final String payMonthLabel;

    // ── identity block, left column ──────────────────────────────────────────
    private final String employeeName;
    private final String employeeNo;
    private final String fatherOrHusbandName;
    private final String designation;
    private final String dateOfJoining;
    private final String dateOfBirth;

    // ── identity block, right column ─────────────────────────────────────────
    private final String pan;
    private final String aadharNo;
    private final String uanNo;
    private final String pfNo;
    private final String esiNo;
    private final String bankAccountNo;

    // ── attendance row ───────────────────────────────────────────────────────
    /** Present days, as paid. */
    private final String presentDays;
    /** Holiday worked days (HW). */
    private final String holidayWorkedDays;
    /** National / festival holiday days. */
    private final String nationalHolidayDays;
    private final String elAvailed;
    private final String elBalance;

    // ── earnings and deductions tables ───────────────────────────────────────
    @Builder.Default
    private final List<Line> earnings = new ArrayList<>();
    @Builder.Default
    private final List<Line> deductions = new ArrayList<>();

    /** Sum of the earnings "scale" column — the per-day rate total. */
    private final String totalScale;
    private final String totalEarnings;
    private final String totalDeductions;

    // ── footer ───────────────────────────────────────────────────────────────
    /** Net pay in words, e.g. "Rupees Sixteen Thousand Eight Hundred Eighteen Only". */
    private final String netPayInWords;
    private final String netPay;

    /**
     * Warns on the slip when the figures came from attendance that was never finalized. A payslip
     * that cannot be trusted must say so on its face rather than looking identical to a real one.
     */
    private final boolean draftAttendance;

    /**
     * One row of the earnings or deductions table.
     *
     * @param particulars the label, e.g. "Bascic+DA" or "PF"
     * @param scale       the per-day rate for earnings; blank for deductions, which have no scale
     * @param amount      the money value
     */
    @Getter
    @Builder
    public static class Line {
        private final String particulars;
        private final String scale;
        private final String amount;
    }
}
