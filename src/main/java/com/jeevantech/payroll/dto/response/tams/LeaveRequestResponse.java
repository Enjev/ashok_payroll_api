package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for leave request details")
public class LeaveRequestResponse {

    @Schema(description = "Header ID", example = "1")
    private Long headerId;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Schema(description = "Approver name", example = "Jane Manager")
    private String approverName;

    @Schema(description = "Approval timestamp")
    private LocalDateTime approvedAt;

    @Schema(description = "Alternate contact employee name", example = "Bob Smith")
    private String alternateEmpName;

    @Schema(description = "Total leave days", example = "2.0")
    private BigDecimal totalDays;

    @Schema(description = "Request status", example = "PENDING")
    private String status;

    @Schema(description = "Comments", example = "Family function")
    private String comments;

    @Schema(description = "Leave details")
    private List<LeaveDetailResponse> details;

    @Schema(description = "Created timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "Leave detail for a specific date")
    public static class LeaveDetailResponse {

        @Schema(description = "Detail ID", example = "1")
        private Long detailId;

        @Schema(description = "Leave date", example = "2024-12-25")
        private LocalDate leaveDate;

        @Schema(description = "Leave type ID", example = "1")
        private Integer leaveTypeId;

        @Schema(description = "Leave code", example = "CL")
        private String leaveCode;

        @Schema(description = "Leave type name", example = "Casual Leave")
        private String leaveName;

        @Schema(description = "Day portion", example = "FULL")
        private String dayPortion;
    }
}

