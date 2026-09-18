package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualAttendanceRequest {

    @NotBlank(message = "Employee number is required")
    private String empNo;

    @NotNull(message = "Attendance date is required")
    private LocalDate attendDate;

    @NotBlank(message = "Status is required")
    private String status;

    private LocalTime inTime;
    private LocalTime outTime;
    
    private Integer overtimeMins;
    private Integer permissionMins;
    private Integer onDutyMins;
    
    private String remarks;
    
    private Integer branchId;
    private Integer shiftId;
}
