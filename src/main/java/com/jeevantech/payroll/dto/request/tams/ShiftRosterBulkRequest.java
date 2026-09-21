package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for assigning shift roster in bulk")
public class ShiftRosterBulkRequest {

    @NotNull(message = "Shift ID is required")
    @Schema(description = "Shift ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer shiftId;

    @NotNull(message = "Effective from date is required")
    @Schema(description = "Effective from date", example = "2024-01-01", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate effectiveFrom;

    @Schema(description = "Effective to date (null for current)", example = "2024-12-31")
    private LocalDate effectiveTo;

    @NotEmpty(message = "Employee numbers list cannot be empty")
    @Schema(description = "List of Employee numbers", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<String> empNos;
}
