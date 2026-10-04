package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A machine that can still be assigned for a date and shift (no audit columns, no lazy relations). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AvailableMachineResponse {
    private Integer machineId;
    private String machineName;
    private Long divisionId;
    private Long departmentId;
}
