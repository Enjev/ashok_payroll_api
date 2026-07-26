package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Face recognition punch request (server-to-server from Face API)")
public class FacePunchRequest {

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Payroll employee number", example = "EMP001")
    private String empNo;

    @NotBlank(message = "Punch direction is required")
    @Pattern(regexp = "^(IN|OUT)$", message = "Punch direction must be IN or OUT")
    @Schema(description = "Punch direction: IN or OUT", example = "IN")
    private String punchDirection;

    @NotBlank(message = "Device username is required")
    @Schema(description = "Device username of the face recognition kiosk", example = "kiosk-front-01")
    private String deviceUsername;

    @NotNull(message = "Face match confidence is required")
    @Schema(description = "Face match confidence score (0.0000-1.0000)", example = "0.9470")
    private BigDecimal faceMatchConfidence;

    @Schema(description = "Punch time (defaults to server current time if not provided)")
    private LocalDateTime punchTime;
}
