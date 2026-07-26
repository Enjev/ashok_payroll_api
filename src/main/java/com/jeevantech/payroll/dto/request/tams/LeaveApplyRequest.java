package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
@Schema(description = "Request object for applying leave")
public class LeaveApplyRequest {

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "EMP001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Size(max = 100, message = "Alternate employee name must not exceed 100 characters")
    @Schema(description = "Alternate contact employee name", example = "John Doe")
    private String alternateEmpName;

    @NotEmpty(message = "At least one leave detail is required")
    @Valid
    @Schema(description = "List of leave details", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<LeaveDetailRequest> details;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "Leave detail for a specific date")
    public static class LeaveDetailRequest {

        @NotNull(message = "Leave date is required")
        @Schema(description = "Leave date", example = "2024-12-25", requiredMode = Schema.RequiredMode.REQUIRED)
        private LocalDate leaveDate;

        @NotNull(message = "Leave type ID is required")
        @Schema(description = "Leave type ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer leaveTypeId;

        @NotBlank(message = "Day portion is required")
        @Schema(description = "Day portion: FULL, FIRST_HALF, SECOND_HALF", example = "FULL", requiredMode = Schema.RequiredMode.REQUIRED)
        private String dayPortion;
    }
}

