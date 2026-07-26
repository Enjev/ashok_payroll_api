package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for holiday details")
public class HolidayResponse {

    @Schema(description = "Holiday ID", example = "1")
    private Integer holidayId;

    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Branch name", example = "Chennai Head Office")
    private String branchName;

    @Schema(description = "Holiday date", example = "2024-01-26")
    private LocalDate holidayDate;

    @Schema(description = "Holiday name", example = "Republic Day")
    private String holidayName;

    @Schema(description = "Day of week", example = "FRIDAY")
    private String dayOfWeek;

    @Schema(description = "Active status", example = "true")
    private Boolean isActive;

    @Schema(description = "Is this a restricted holiday? Restricted holidays are optional", example = "false")
    private Boolean isRestrictedHoliday;

    @Schema(description = "Created by user")
    private String createdBy;

    @Schema(description = "Creation timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated by user")
    private String updatedBy;

    @Schema(description = "Update timestamp")
    private LocalDateTime updatedDateTime;
}

