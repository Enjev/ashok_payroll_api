package com.jeevantech.payroll.dto.response.employee;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for resignation details")
public class ResignationResponse {

    @Schema(description = "Resignation ID", example = "1")
    private Integer id;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name")
    private String employeeName;

    @Schema(description = "Employee designation")
    private String designation;

    @Schema(description = "Employee designation ID")
    private Integer designationId;

    @Schema(description = "Employee department")
    private String department;

    @Schema(description = "Employee department ID")
    private Integer departmentId;

    @Schema(description = "Employee branch")
    private String branch;

    @Schema(description = "Employee branch ID")
    private Integer branchId;

    @Schema(description = "Employee division")
    private String division;

    @Schema(description = "Employee division ID")
    private Integer divisionId;

    @Schema(description = "Salary category")
    private String salaryCategory;

    @Schema(description = "Salary category ID")
    private Integer salaryCategoryId;

    @Schema(description = "Gender")
    private String gender;

    @Schema(description = "Accommodation")
    private String accommodation;

    @Schema(description = "Accommodation ID")
    private Integer accommodationId;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    @Schema(description = "Last working day", example = "2026-06-15")
    private LocalDate lastWorkingDay;

    @Schema(description = "Reason for exit", example = "better_opportunity")
    private String reasonForExit;

    @Schema(description = "Other reason (if reason is 'Other')")
    private String otherReason;

    @Schema(description = "Personal email address", example = "john.doe@gmail.com")
    private String personalEmailAddress;

    @Schema(description = "Additional notes")
    private String notes;

    @Schema(description = "Resignation letter URL")
    private String resignationLetter;

    @Schema(description = "Current status", example = "PENDING_APPROVAL")
    private String status;

    @Schema(description = "Approver employee number")
    private String approverEmpNo;

    /** Set only when support decided; employees are identified by approverEmpNo. */
    private String approverName;

    @Schema(description = "Approver remarks")
    private String approverRemarks;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    @Schema(description = "Approval date")
    private LocalDate approvalDate;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    @Schema(description = "Creation timestamp")
    private LocalDateTime createdAt;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    @Schema(description = "Last update timestamp")
    private LocalDateTime updatedAt;
}
