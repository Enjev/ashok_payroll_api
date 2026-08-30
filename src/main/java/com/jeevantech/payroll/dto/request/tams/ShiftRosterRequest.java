package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for assigning shift roster")
public class ShiftRosterRequest {

    @Schema(description = "Roster ID (for updates)", example = "1")
    private Integer rosterId;

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "EMP001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @NotNull(message = "Shift ID is required")
    @Schema(description = "Shift ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer shiftId;

    @NotNull(message = "Branch ID is required")
    @Schema(description = "Branch ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer branchId;

    @NotNull(message = "Effective from date is required")
    @Schema(description = "Effective from date", example = "2024-01-01", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate effectiveFrom;

    @Schema(description = "Effective to date (null for current)", example = "2024-12-31")
    private LocalDate effectiveTo;

    /**
     * Pins the assignment so the shift-rotation job leaves it alone. Rotation moves every unlocked
     * employee whose shift is part of the loop, however the row got there, so a deliberate placement
     * has to say so.
     */
    private Boolean isLocked;
}

