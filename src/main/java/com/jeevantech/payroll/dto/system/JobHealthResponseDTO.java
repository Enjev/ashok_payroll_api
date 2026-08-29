package com.jeevantech.payroll.dto.system;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobHealthResponseDTO {
    private String status; // HEALTHY, DEGRADED, RUNNING, IDLE
    private LocalDateTime serverTime;
    private long totalRunsToday;
    private long successRunsToday;
    private long failedRunsToday;
    private long runningJobsCount;
    private double successRatePercent;
    private List<SchedulerInfoDTO> schedulers;
    private List<JobRunResponseDTO> recentRuns;
}
