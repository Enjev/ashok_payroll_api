package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for approving/rejecting overtime")
public class OvertimeApprovalRequest {

    @NotBlank(message = "Approver employee number is required")
    @Schema(description = "Approver employee number", example = "EMP002", requiredMode = Schema.RequiredMode.REQUIRED)
    private String approverEmpNo;

    @Size(max = 500, message = "Comments must not exceed 500 characters")
    @Schema(description = "Approval/rejection comments", example = "Approved for project work")
    private String comments;
}

