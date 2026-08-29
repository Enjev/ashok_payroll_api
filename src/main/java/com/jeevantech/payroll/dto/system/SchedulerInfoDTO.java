package com.jeevantech.payroll.dto.system;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SchedulerInfoDTO {
    private String jobType;
    private String name;
    private String cronExpression;
    private String humanSchedule;
    private String description;
    private boolean enabled;
    private String lastRunStatus;
    private LocalDateTime lastRunTime;
    private String lastPeriod;
}
