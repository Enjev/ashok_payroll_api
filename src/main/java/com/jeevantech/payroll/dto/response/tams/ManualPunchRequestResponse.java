package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * A manual punch-in request with the day as it stood when it was raised ({@code current*}), the
 * change it will make ({@code proposed*}), and who requested, approved or rejected it.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualPunchRequestResponse {
    private Long id;

    private String empNo;
    private String empName;
    private String departmentName;
    private String branchName;

    private LocalDate attendDate;
    private Integer branchId;
    private Integer shiftId;
    private String shiftName;

    // Before
    private String currentStatus;
    private LocalTime currentFirstIn;
    private LocalTime currentLastOut;
    private BigDecimal currentWorkHours;
    private Integer currentPunchCount;
    private Boolean currentIsManualOverride;

    // After
    private String proposedStatus;
    private LocalTime proposedInTime;
    private LocalTime proposedOutTime;
    private Integer proposedOvertimeMins;
    private Integer proposedPermissionMins;
    private Integer proposedOnDutyMins;
    private String remarks;

    // Workflow
    private String status;
    private Integer currentLevel;

    private String requestedByEmpNo;
    private String requestedByName;
    private LocalDateTime requestedAt;

    private String approverEmpNo;
    private String approverName;
    private String approverNotes;
    private LocalDateTime approvedAt;

    private String rejectedBy;
    private String rejectedByName;
    private LocalDateTime rejectedAt;
    private String rejectionReason;

    private Long appliedSummaryId;
}
