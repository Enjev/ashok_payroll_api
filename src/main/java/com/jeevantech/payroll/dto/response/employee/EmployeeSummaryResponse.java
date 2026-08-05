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
public class EmployeeSummaryResponse {
    private String empNo;
    private String empName;
    private String status;
    private String gender;
    private LocalDate dob;
    private String department;
    private String designation;
    private String email;
    private String mobileNo;
    private String photo;
    private LocalDate dateOfJoining;
    private String branchName;
    private String branchCode;
    private Integer branchId;
    private String salaryCategoryName;
    private String reportingTo;
}

