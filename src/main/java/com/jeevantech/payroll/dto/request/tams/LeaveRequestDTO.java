package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Simplified Leave Request DTO - Market Standard Approach
 * 
 * Single request object for applying leave with from/to date range.
 * This follows the industry-standard pattern used by popular HRMS systems.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for applying leave - simplified single table approach")
public class LeaveRequestDTO {

    @Schema(description = "Leave Request ID (for updates)", example = "1")
    private Long leaveRequestId;

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "EMP001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @NotNull(message = "Leave type ID is required")
    @Schema(description = "Leave type ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer leaveTypeId;

    @NotNull(message = "From date is required")
    @Schema(description = "Leave start date", example = "2024-12-25", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate fromDate;

    @NotNull(message = "To date is required")
    @Schema(description = "Leave end date", example = "2024-12-27", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate toDate;

    @NotBlank(message = "From day portion is required")
    @Pattern(regexp = "^(FULL|FIRST_HALF|SECOND_HALF)$", message = "Invalid day portion. Must be FULL, FIRST_HALF, or SECOND_HALF")
    @Schema(description = "Day portion for start date: FULL, FIRST_HALF, SECOND_HALF", example = "FULL", requiredMode = Schema.RequiredMode.REQUIRED)
    @Builder.Default
    private String fromDayPortion = "FULL";

    @NotBlank(message = "To day portion is required")
    @Pattern(regexp = "^(FULL|FIRST_HALF|SECOND_HALF)$", message = "Invalid day portion. Must be FULL, FIRST_HALF, or SECOND_HALF")
    @Schema(description = "Day portion for end date: FULL, FIRST_HALF, SECOND_HALF", example = "FULL", requiredMode = Schema.RequiredMode.REQUIRED)
    @Builder.Default
    private String toDayPortion = "FULL";

    @Schema(description = "Number of leave days (auto-calculated if not provided)", example = "3.0")
    private BigDecimal numberOfDays;

    @Size(max = 500, message = "Reason must not exceed 500 characters")
    @Schema(description = "Reason for leave", example = "Family vacation")
    private String reason;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Size(max = 100, message = "Alternate contact name must not exceed 100 characters")
    @Schema(description = "Alternate contact person name during leave", example = "John Doe")
    private String alternateContactName;

    @Schema(description = "Attachment file path/URL", example = "http://s3.example.com/...")
    private String attachmentPath;

    /**
     * Custom validation to ensure from_date <= to_date
     */
    @AssertTrue(message = "From date must be before or equal to To date")
    @Schema(hidden = true)
    public boolean isValidDateRange() {
        if (fromDate == null || toDate == null) {
            return true; // Let @NotNull handle null validation
        }
        return !fromDate.isAfter(toDate);
    }

    /**
     * Custom validation for half-day leaves
     */
    @AssertTrue(message = "For single day half-day leave, from and to day portions must match")
    @Schema(hidden = true)
    public boolean isValidHalfDayLeave() {
        if (fromDate == null || toDate == null) {
            return true;
        }
        // For single day leave, if one is half day, both should indicate the same half
        if (fromDate.equals(toDate)) {
            // Single day - both portions should be same or one should be FULL
            if (fromDayPortion != null && toDayPortion != null
                    && !"FULL".equals(fromDayPortion) && !"FULL".equals(toDayPortion)) {
                return fromDayPortion.equals(toDayPortion);
            }
        }
        return true;
    }
}

