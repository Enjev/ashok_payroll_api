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
@Schema(description = "Request object for resignation withdrawal")
public class ResignationWithdrawRequest {

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Size(max = 500, message = "Withdrawal reason must not exceed 500 characters")
    @Schema(description = "Reason for withdrawal")
    private String withdrawalReason;
}
