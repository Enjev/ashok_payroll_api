package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Simplified Leave Request Response DTO - Market Standard Approach
 * 
 * Single response object containing all leave request details in a flat structure.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for leave request - simplified single table approach")
public class LeaveRequestResponseDTO {

    @Schema(description = "Leave Request ID", example = "1")
    private Long leaveRequestId;

    // Employee Info
    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Department name", example = "Human Resources")
    private String deptName;

    @Schema(description = "Department ID", example = "101")
    private Integer departmentId;


    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Division ID", example = "1")
    private Integer divisionId;

    @Schema(description = "Designation ID", example = "1")
    private Integer designationId;

    @Schema(description = "Salary Category ID", example = "1")
    private Integer salaryCategoryId;

    @Schema(description = "Gender", example = "Male")
    private String gender;

    @Schema(description = "Accommodation ID", example = "1")
    private Integer accommodationId;
    // Leave Type Info
    @Schema(description = "Leave type ID", example = "1")
    private Integer leaveTypeId;

    @Schema(description = "Leave type code", example = "CL")
    private String leaveCode;

    @Schema(description = "Leave type name", example = "Casual Leave")
    private String leaveName;

    // Leave Period
    @Schema(description = "Leave start date", example = "2024-12-25")
    private LocalDate fromDate;

    @Schema(description = "Leave end date", example = "2024-12-27")
    private LocalDate toDate;

    @Schema(description = "Day portion for start date", example = "FULL")
    private String fromDayPortion;

    @Schema(description = "Day portion for end date", example = "FULL")
    private String toDayPortion;

    @Schema(description = "Total number of leave days", example = "3.0")
    private BigDecimal numberOfDays;

    @Schema(description = "Reason for leave", example = "Family vacation")
    private String reason;

    // Approval Info
    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Schema(description = "Approver name", example = "Jane Manager")
    private String approverName;

    @Schema(description = "Approval timestamp")
    private LocalDateTime approvedAt;

    @Schema(description = "Request status: PENDING, APPROVED, REJECTED, CANCELLED, WITHDRAWN", example = "PENDING")
    private String status;

    @Schema(description = "Approver comments", example = "Approved. Have a nice vacation!")
    private String approverComments;

    // Contact Info
    @Schema(description = "Alternate contact person name during leave", example = "Bob Smith")
    private String alternateContactName;

    // Attachment
    @Schema(description = "Attachment file path/URL (for medical certificates, etc.)")
    private String attachmentPath;

    // Audit Info
    @Schema(description = "Created by user")
    private String createdBy;

    @Schema(description = "Created timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated by user")
    private String updatedBy;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;

    // Calculated/Display Fields
    @Schema(description = "Leave period display string", example = "Dec 25 - Dec 27, 2024")
    private String leavePeriodDisplay;

    @Schema(description = "Status badge color for UI", example = "warning")
    private String statusBadgeColor;

    /**
     * Get status badge color for UI display
     */
    public String getStatusBadgeColor() {
        if (status == null) return "secondary";
        return switch (status) {
            case "PENDING" -> "warning";
            case "APPROVED" -> "success";
            case "REJECTED" -> "danger";
            case "CANCELLED", "WITHDRAWN" -> "secondary";
            default -> "secondary";
        };
    }

    /**
     * Get formatted leave period display
     */
    public String getLeavePeriodDisplay() {
        if (fromDate == null || toDate == null) return "";
        
        java.time.format.DateTimeFormatter formatter = 
            java.time.format.DateTimeFormatter.ofPattern("MMM dd, yyyy");
        
        if (fromDate.equals(toDate)) {
            String dayInfo = "FULL".equals(fromDayPortion) ? "" : " (" + fromDayPortion.replace("_", " ") + ")";
            return fromDate.format(formatter) + dayInfo;
        }
        
        return fromDate.format(formatter) + " - " + toDate.format(formatter);
    }
}


