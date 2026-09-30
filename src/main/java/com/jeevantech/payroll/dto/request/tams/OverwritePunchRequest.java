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
public class OverwritePunchRequest {

    @NotBlank(message = "Employee number is required")
    private String empNo;

    @NotNull(message = "Attendance date is required")
    private LocalDate attendDate;

    private LocalTime inTime;
    
    private LocalTime outTime;

    private String remarks;
}
