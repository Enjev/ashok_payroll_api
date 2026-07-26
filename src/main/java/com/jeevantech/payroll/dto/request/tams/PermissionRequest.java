package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for applying permission/on-duty")
public class PermissionRequest {

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "EMP001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @NotBlank(message = "Request type is required")
    @Pattern(regexp = "^(PERMISSION|ON_DUTY)$", message = "Request type must be PERMISSION or ON_DUTY")
    @Schema(description = "Request type: PERMISSION or ON_DUTY", example = "PERMISSION", requiredMode = Schema.RequiredMode.REQUIRED)
    private String reqType;

    @NotNull(message = "Request date is required")
    @Schema(description = "Request date", example = "2024-12-25", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate reqDate;

    @NotNull(message = "From time is required")
    @Schema(description = "From time", example = "14:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalTime fromTime;

    @NotNull(message = "To time is required")
    @Schema(description = "To time", example = "16:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalTime toTime;

    @Size(max = 255, message = "Client name must not exceed 255 characters")
    @Schema(description = "Client name (for ON_DUTY)", example = "ABC Corp")
    private String clientName;

    @Size(max = 255, message = "Client location must not exceed 255 characters")
    @Schema(description = "Client location (for ON_DUTY)", example = "Chennai")
    private String clientLocation;

    @Size(max = 100, message = "Alternate employee name must not exceed 100 characters")
    @Schema(description = "Alternate contact employee name", example = "John Doe")
    private String alternateEmpName;

    @Size(max = 500, message = "Reason must not exceed 500 characters")
    @Schema(description = "Reason for permission/OD", example = "Personal work")
    private String reason;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;
}

