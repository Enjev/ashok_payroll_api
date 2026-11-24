package com.jeevantech.payroll.dto.response.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One employee's current EL position, for the EL list screen. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ElSummaryResponse {
    private String empNo;
    private String empName;
    private String department;
    private String designation;
    private String branch;
    private String category;
    private LocalDate dateOfJoining;

    /** Imported cut-over ({@code YYYY-MM}); null when no opening has been set. */
    private String openingAsOfMonth;
    private BigDecimal openingWorkedDays;
    private BigDecimal openingRemainingDays;
    private BigDecimal openingElBalance;
    private boolean openingMissing;

    /** Latest month calculated here ({@code YYYY-MM}), null when none yet. */
    private String latestLedgerMonth;
    private BigDecimal cumWorkedDays;
    private BigDecimal remainingDays;
    /** Whole EL days available now. Meaningful only when {@link #eligible}; show "Nil" otherwise. */
    private BigDecimal elBalance;
    /** Cumulative worked days since joining have reached 240. */
    private boolean eligible;
    /** Worked days still needed to reach 240, zero once eligible. */
    private BigDecimal daysToEligible;

    private BigDecimal salaryRate;
    /** Live (PENDING or PAID) grant, if any, for the month the screen is filtered on. */
    private Long grantId;
    private String grantPayMonth;
    private BigDecimal grantDays;
    private BigDecimal grantAmount;
    private String grantStatus;
    private String grantPaymentMode;
}
