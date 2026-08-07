package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for validating punch conflicts")
public class PunchValidationRequest {

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "JTDI008", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @NotNull(message = "Punch date is required")
    @Schema(description = "Punch date", example = "2026-05-02", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate punchDate;

    @NotBlank(message = "Punch direction is required")
    @Pattern(regexp = "^(IN|OUT)$", message = "Punch direction must be IN or OUT")
    @Schema(description = "Punch direction: IN or OUT", example = "IN", requiredMode = Schema.RequiredMode.REQUIRED)
    private String punchDirection;
    
    @Schema(description = "Exact time of punch. If omitted, current time is used.", example = "2026-05-02T09:00:00")
    private java.time.LocalDateTime punchTime;
}
