package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for creating/updating a holiday")
public class HolidayRequest {

    @Schema(description = "Holiday ID (for updates)", example = "1")
    private Integer holidayId;

    @NotNull(message = "Branch ID is required")
    @Schema(description = "Branch ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer branchId;

    @NotNull(message = "Holiday date is required")
    @Schema(description = "Holiday date", example = "2024-01-26", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate holidayDate;

    @NotBlank(message = "Holiday name is required")
    @Size(max = 100, message = "Holiday name must not exceed 100 characters")
    @Schema(description = "Holiday name", example = "Republic Day", requiredMode = Schema.RequiredMode.REQUIRED)
    private String holidayName;

    @Schema(description = "Active status", example = "true")
    @Builder.Default
    private Boolean isActive = true;

    @Schema(description = "Is this a restricted holiday? Restricted holidays are optional - employees can work and use the leave on another day", example = "false")
    @Builder.Default
    private Boolean isRestrictedHoliday = false;
}

