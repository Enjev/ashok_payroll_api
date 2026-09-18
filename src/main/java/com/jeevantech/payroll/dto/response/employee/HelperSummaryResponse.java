package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperSummaryResponse {
    private String empNo;
    private String empName;
    private String email;
    private String mobileNo;
    private LocalDate dob;
    private Integer age;
    private String department;
    private Integer departmentId;
    private String division;
    private Integer divisionId;
    private String accommodation;
    private Integer accommodationId;
    private String branchName;
    private Integer branchId;
    private String designation;
    private Integer designationId;
    private String salaryCategory;
    private Integer salaryCategoryId;
    private String status;

    // Certificate details
    private String certificateNumber;
    private String certificateUploadUrl;
    private LocalDate certificateDate;
    private Integer certificateValidityDays;
    private LocalDate certificateExpiryDate;
    private String certificateStatus; // Active / Inactive
    private String certificateRenewalStatus; // Up to date / Renewal Due / Renewal Overdue / Pending
    private String notes;
}
