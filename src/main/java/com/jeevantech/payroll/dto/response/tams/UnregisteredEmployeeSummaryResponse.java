package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnregisteredEmployeeSummaryResponse {
    private String employeeCode;
    private long pendingPunchCount;
    private LocalDateTime earliestPunchTime;
    private LocalDateTime latestPunchTime;
    private boolean employeeExistsInMaster;
    private String matchedEmployeeName;
    private String matchedEmpNo;
}
