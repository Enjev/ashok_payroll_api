package com.jeevantech.payroll.dto.response.tams;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Response DTO for EmpAttendMonthlySummary.
 * Used by the monthly consolidation controller and returned to the payroll engine.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AttendanceMonthlySummaryResponse {

    private Long monthlySummaryId;
    private String empNo;
    private String empName;

    private Integer branchId;
    private String branchName;

    private Integer divisionId;
    private String  divisionName;
    private Integer departmentId;
    private String  departmentName;
    private Integer designationId;
    private String  designationName;
    private Integer salaryCategoryId;
    private String  salaryCategoryName;
    private Integer accommodationId;
    private String  accommodationName;
    private String  gender;

    private Integer summaryYear;
    private Integer summaryMonth;

    /** Total working days in the period (calendar days − weekOffs − holidays). */
    private Integer totalWorkingDays;

    private BigDecimal presentDays;
    private BigDecimal absentDays;
    private BigDecimal leaveDays;
    private BigDecimal elDays;
    private Integer    holidayDays;

    /**
     * Holidays the employee actually WORKED — paid at 2x (double wages) by the salary engine, with
     * the premium counting towards both the PF and ESI bases.
     */
    private Integer    holidayWorkedDays;
    private Integer    weekOffDays;
    private BigDecimal onDutyDays;
    private Integer    halfDayCount;
    private BigDecimal totalWorkHours;

    /** Loss-of-Pay days used by the salary engine as the deduction base. */
    private BigDecimal lopDays;

    /**
     * DRAFT → consolidated but not yet locked.
     * FINALIZED → locked; salary can be computed against this record.
     */
    private String status;

    private String        finalizedBy;
    private LocalDateTime finalizedAt;

    private LocalDateTime createdDateTime;
    private LocalDateTime updatedDateTime;

    // ── Payroll-gate metadata ──────────────────────────────────────────────

    /**
     * Count of unresolved requiresAction daily records in this month.
     * > 0 means finalization is blocked.
     */
    private Integer unresolvedActionCount;

    // ── Freshness ──────────────────────────────────────────────────────────

    /**
     * True when daily attendance changed after these figures were computed. A stale summary cannot be
     * finalized (finalize re-computes it first); the page shows it so nobody reads old numbers.
     */
    private Boolean stale;

    private LocalDateTime lastConsolidatedAt;
}
