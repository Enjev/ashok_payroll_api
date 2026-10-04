package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

    /** Why the day's punches are being replaced. Mandatory; written to the overwrite audit trail. */
    @NotBlank(message = "A reason for the overwrite is required")
    @Size(max = 500, message = "Reason must be at most 500 characters")
    private String reason;
}
