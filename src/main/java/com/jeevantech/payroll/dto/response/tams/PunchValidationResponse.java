package com.jeevantech.payroll.dto.response.tams;

import lombok.*;


/**
 * Response DTO for punch validation
 * Returns validation status and conflicts (approved leave, holiday, weekoff) before confirming punch
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PunchValidationResponse {

    /**
     * Indicates if punch can proceed (always true unless punch is blocked for technical reasons).
     * true  = Punch can proceed
     * false = Punch is BLOCKED (e.g. too early before allowed window)
     */
    private boolean valid;

    /**
     * Type of conflict detected (if any).
     * Possible values: "APPROVED_LEAVE", "HOLIDAY", "WEEKOFF", "NONE"
     * Note: conflicts do NOT block the punch — they trigger a warning + requiresAction flag.
     */
    private String conflictType;

    /**
     * Human-readable message explaining the conflict or block reason.
     */
    private String message;

    /**
     * Details about the conflict (if any).
     */
    private ConflictDetails conflictDetails;

    /**
     * True when this attendance record needs HR attention after punch is recorded.
     * Set for: WORKED_ON_LEAVE, WORKED_ON_HOLIDAY, WORKED_ON_WEEKOFF.
     */
    private boolean requiresAction;

    /**
     * The action type to set on the attendance record.
     * Values: WORKED_ON_LEAVE | WORKED_ON_HOLIDAY | WORKED_ON_WEEKOFF
     */
    private String actionType;

    // ==================== Nested DTO ====================

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ConflictDetails {

        /**
         * For APPROVED_LEAVE: Leave ID
         * For HOLIDAY: Holiday name
         * For WEEKOFF: Day name (e.g., "Sunday")
         */
        private String conflictName;

        /**
         * Additional details (leave type, holiday date, etc.)
         */
        private String details;

        /**
         * Leave request ID (only for APPROVED_LEAVE)
         */
        private Long leaveRequestId;

        /**
         * Whether this is an optional/restricted holiday
         */
        private boolean isOptional;
    }
}
