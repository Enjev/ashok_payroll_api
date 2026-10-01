package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for permission/on-duty details")
public class PermissionResponse {

    @Schema(description = "Permission ID", example = "1")
    private Long permId;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Branch name", example = "Chennai Head Office")
    private String branchName;

    @Schema(description = "Department ID", example = "10")
    private Integer departmentId;

    @Schema(description = "Department name", example = "Engineering")
    private String deptName;

    @Schema(description = "Request type", example = "PERMISSION")
    private String reqType;

    @Schema(description = "Request date", example = "2024-12-25")
    private LocalDate reqDate;

    @Schema(description = "From time", example = "14:00")
    private LocalTime fromTime;

    @Schema(description = "To time", example = "16:00")
    private LocalTime toTime;

    @Schema(description = "Duration in minutes", example = "120")
    private Integer durationMins;

    @Schema(description = "Duration formatted", example = "2:00")
    private String durationFormatted;

    @Schema(description = "Client name (for ON_DUTY)", example = "ABC Corp")
    private String clientName;

    @Schema(description = "Client location (for ON_DUTY)", example = "Chennai")
    private String clientLocation;

    @Schema(description = "Alternate contact employee name", example = "Bob Smith")
    private String alternateEmpName;

    @Schema(description = "Reason", example = "Personal work")
    private String reason;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Schema(description = "Approver name", example = "Jane Manager")
    private String approverName;

    @Schema(description = "Approval timestamp")
    private LocalDateTime approvedAt;

    @Schema(description = "Request status", example = "PENDING")
    private String status;

    @Schema(description = "Comments", example = "Approved")
    private String comments;

    @Schema(description = "Created timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;
}


