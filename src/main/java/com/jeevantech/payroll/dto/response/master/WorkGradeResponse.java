package com.jeevantech.payroll.dto.response.master;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class WorkGradeResponse {
    private Integer workGradeId;
    private String grade;
    private Long divisionId;
    private Long departmentId;
    private List<Long> workCapacityId;
    private List<Long> jobDetailId;
    private BigDecimal efficiency;
    private BigDecimal salary;
    private Integer isActive;
    
    private String divisionName;
    private String departmentName;
    private String workCapacityName;
    private String jobDetailName;
}
