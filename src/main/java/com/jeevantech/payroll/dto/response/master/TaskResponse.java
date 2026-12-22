package com.jeevantech.payroll.dto.response.master;

import lombok.Data;

@Data
public class TaskResponse {
    private Integer taskId;
    private String taskName;
    private Integer minPersons;
    private Integer maxPersons;
    private Long divisionId;
    private Long departmentId;
    private String divisionName;
    private String departmentName;
    private Integer isActive;
}
