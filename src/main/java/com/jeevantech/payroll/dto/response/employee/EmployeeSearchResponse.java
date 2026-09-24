package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeSearchResponse {
    private String empNo;
    private String empName;
    private String departmentName;
    private String designationName;
    private String branchName;
    private String categoryName;
}
