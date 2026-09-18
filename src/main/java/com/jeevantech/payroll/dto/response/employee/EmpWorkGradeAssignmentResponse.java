package com.jeevantech.payroll.dto.response.employee;

import lombok.Data;
import java.time.LocalDate;
import java.math.BigDecimal;

@Data
public class EmpWorkGradeAssignmentResponse {
    private Long id;
    private String empNo;
    private String empName;
    private Integer workGradeId;
    private String gradeName;
    private LocalDate effectiveDate;
    private String status;
    private String skill;
    private java.util.List<Integer> additionalWorkGradeIds;
    private java.util.List<String> additionalGradeNames;
    private BigDecimal incrementSalary;
    private BigDecimal totalSalary;
}
