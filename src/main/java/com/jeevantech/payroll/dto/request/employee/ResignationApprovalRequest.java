package com.jeevantech.payroll.dto.request.employee;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for resignation approval, rejection, or withdrawal")
public class ResignationApprovalRequest {

    @Schema(description = "Approver employee number (required for approval/rejection)", example = "EMP002")
    private String approverEmpNo;

    @Size(max = 500, message = "Remarks must not exceed 500 characters")
    @Schema(description = "Approval/rejection remarks", example = "Approved - note handover details")
    private String approverRemarks;
}
