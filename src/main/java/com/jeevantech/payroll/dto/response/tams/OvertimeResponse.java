package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for overtime details")
public class OvertimeResponse {

    @Schema(description = "Overtime ID", example = "1")
    private Long overtimeId;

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

    @Schema(description = "Division ID", example = "5")
    private Integer divisionId;

    @Schema(description = "Division name", example = "Spinning")
    private String division;

    @Schema(description = "Shift code", example = "FS")
    private String shiftCode;

    @Schema(description = "Shift name", example = "First Shift")
    private String shift;

    @Schema(description = "Designation ID", example = "10")
    private Integer designationId;

    @Schema(description = "Designation name", example = "Operator")
    private String designation;

    @Schema(description = "Salary category ID", example = "2")
    private Integer salaryCategoryId;

    @Schema(description = "Salary category name", example = "WORKER")
    private String salaryCategory;

    @Schema(description = "Employee gender", example = "Male")
    private String gender;

    @Schema(description = "Accommodation ID", example = "3")
    private Integer accommodationId;

    @Schema(description = "Accommodation name", example = "Hostel")
    private String accommodation;

    @Schema(description = "Overtime date", example = "2024-12-25")
    private LocalDate overtimeDate;

    @Schema(description = "OT start time", example = "18:00")
    private LocalTime otStartTime;

    @Schema(description = "OT end time", example = "21:00")
    private LocalTime otEndTime;

    @Schema(description = "Total OT minutes", example = "180")
    private Integer otMinutes;

    @Schema(description = "OT hours formatted", example = "3:00")
    private String otHoursFormatted;

    @Schema(description = "OT rate multiplier", example = "1.5")
    private BigDecimal otRateMultiplier;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Schema(description = "Approver name", example = "Jane Manager")
    private String approverName;

    @Schema(description = "Approval timestamp")
    private LocalDateTime approvedAt;

    @Schema(description = "Request status", example = "PENDING")
    private String status;

    @Schema(description = "Employee's reason for overtime", example = "Project deadline work")
    private String reason;

    @Schema(description = "Approver's comments/remarks", example = "Approved for critical project")
    private String comments;

    @Schema(description = "Created timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;

    @Schema(description = "Where the request came from: EMPLOYEE_REQUEST or ATTENDANCE_CORRECTION",
            example = "ATTENDANCE_CORRECTION")
    private String source;

    @Schema(description = "Staging record that raised this request, when it came from an attendance correction",
            example = "3485")
    private Long decideId;
}

