package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "Response object for leave balance details")
public class LeaveBalanceResponse {

    @Schema(description = "Balance ID", example = "1")
    private Long balanceId;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Leave type ID", example = "1")
    private Integer leaveTypeId;

    @Schema(description = "Leave code", example = "CL")
    private String leaveCode;

    @Schema(description = "Leave type name", example = "Casual Leave")
    private String leaveName;

    @Schema(description = "Financial year", example = "2024-25")
    private String financialYear;

    @Schema(description = "Opening balance", example = "12.0")
    private BigDecimal openingBalance;

    @Schema(description = "Accrued this year", example = "0.0")
    private BigDecimal accruedCount;

    @Schema(description = "Leaves utilized", example = "3.0")
    private BigDecimal utilizedCount;

    @Schema(description = "Lapsed leaves", example = "0.0")
    private BigDecimal lapsedCount;

    @Schema(description = "Encashed leaves", example = "0.0")
    private BigDecimal encashedCount;

    @Schema(description = "Closing balance", example = "9.0")
    private BigDecimal closingBalance;

    @Schema(description = "Available balance", example = "9.0")
    private BigDecimal availableBalance;

    @Schema(description = "Pending leave requests (not yet approved)", example = "2.0")
    private BigDecimal pendingCount;

    @Schema(description = "Remaining leave after pending requests", example = "7.0")
    private BigDecimal remainingCount;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;
}
