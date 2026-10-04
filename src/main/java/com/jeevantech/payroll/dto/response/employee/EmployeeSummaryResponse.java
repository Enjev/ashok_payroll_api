package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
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
    private String division;
    private String designation;
    private String accommodation;
    private String email;
    private String mobileNo;
    private String photo;
    private LocalDate dateOfJoining;
    private String branchName;
    private String branchCode;
    private Integer branchId;
    private String salaryCategoryName;
    private String reportingTo;

    /** Populated only when the employee belongs to Worker category.
     *  Sourced from the active EmpWorkGradeAssignment.totalSalary. */
    private BigDecimal gradeSalary;

    /** Grade name from the active EmpWorkGradeAssignment, for display purposes. */
    private String gradeAssigned;
}

