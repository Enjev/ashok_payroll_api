package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Request to confirm and record a punch after conflict validation.
 * Leave is NOT cancelled — conflicts are flagged for HR review via requiresAction.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConfirmPunchRequest {

    @NotNull(message = "Employee number is required")
    private String empNo;

    @NotNull(message = "Branch ID is required")
    private Integer branchId;

    @NotNull(message = "Punch direction is required")
    private String punchDirection;

    /** Punch time (defaults to current time if null) */
    private LocalDateTime punchTime;

    private String deviceId;

    private String punchLocation;

    /**
     * True when a conflict was detected (WORKED_ON_LEAVE / WORKED_ON_HOLIDAY / WORKED_ON_WEEKOFF).
     * Passed from PunchValidationResponse.requiresAction.
     */
    @Builder.Default
    private boolean requiresAction = false;

    /**
     * The action type from PunchValidationResponse.actionType.
     * Values: WORKED_ON_LEAVE | WORKED_ON_HOLIDAY | WORKED_ON_WEEKOFF
     */
    private String actionType;

    /** Reason for proceeding (optional free text) */
    private String reason;
}
