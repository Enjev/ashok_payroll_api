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
public class JobRunResponseDTO {
    private Long id;
    private String jobType;
    private String period;
    private String status; // RUNNING, COMPLETED, FAILED
    private String triggerType; // CRON, MANUAL
    private String triggeredBy;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Long durationSeconds;
    private Integer employeesTotal;
    private Integer employeesOk;
    private Integer employeesFailed;
    private Integer employeesSkipped;
    private String remarks;
    private String resultStorageKey;
}
