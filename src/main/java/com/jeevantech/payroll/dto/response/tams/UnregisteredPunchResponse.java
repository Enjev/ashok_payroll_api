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
public class UnregisteredPunchResponse {
    private Long id;
    private String employeeCode;
    private String deviceSerial;
    private String deviceId;
    private LocalDateTime punchTime;
    private String punchDirection;
    private String punchType;
    private String punchSource;
    private String status;
    private String resolvedEmpNo;
    private String resolvedEmployeeName;
    private LocalDateTime resolvedAt;
    private String resolvedBy;
    private String notes;
    private LocalDateTime createdAt;
}
