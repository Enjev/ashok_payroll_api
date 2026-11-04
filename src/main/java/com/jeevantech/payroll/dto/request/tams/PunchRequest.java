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
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for recording punch")
public class PunchRequest {

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "EMP001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @NotNull(message = "Branch ID is required")
    @Schema(description = "Branch ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer branchId;

    @Schema(description = "Punch time (defaults to current time if not provided)")
    private LocalDateTime punchTime;

    @NotBlank(message = "Punch direction is required")
    @Pattern(regexp = "^(IN|OUT)$", message = "Punch direction must be IN or OUT")
    @Schema(description = "Punch direction: IN or OUT", example = "IN", requiredMode = Schema.RequiredMode.REQUIRED)
    private String punchDirection;

    @Schema(description = "Optional shift ID for manual or assigned punch")
    private Integer shiftId;

    @Size(max = 50, message = "Device ID must not exceed 50 characters")
    @Schema(description = "Biometric device ID", example = "BIO-001")
    private String deviceId;

    @Size(max = 255, message = "Punch location must not exceed 255 characters")
    @Schema(description = "Punch location", example = "Main Entrance")
    private String punchLocation;

    @Schema(description = "Punch source: MANUAL, FACE, DEVICE, or ESSL. Defaults to MANUAL.", example = "ESSL",
            allowableValues = {"MANUAL", "FACE", "DEVICE", "ESSL"})
    private String punchSource;

    @Schema(description = "Attendance day the punch belongs to. Set by manual entry and punch overwrite, where "
            + "the operator names the day; when null the day is worked out from the punch time and shifts.",
            hidden = true)
    private LocalDate attendDate;
}
