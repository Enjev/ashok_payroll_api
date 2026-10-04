package com.jeevantech.payroll.dto.response.master;

import lombok.Data;

@Data
public class TaskResponse {
    private Integer taskId;
    private String taskName;
    private Integer minPersons;
    private Integer maxPersons;
    private Integer isActive;
}
