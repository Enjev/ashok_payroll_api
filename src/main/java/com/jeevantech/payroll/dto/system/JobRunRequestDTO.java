package com.jeevantech.payroll.dto.system;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobRunRequestDTO {
    @NotBlank(message = "Job type is required")
    private String jobType; // ATTENDANCE_DAILY, ATTENDANCE_RANGE, ATTENDANCE_MONTHLY_CONSOLIDATION, TOKEN_CLEANUP, RESIGNATION_INACTIVATION

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate targetDate; // For ATTENDANCE_DAILY

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate; // For ATTENDANCE_RANGE

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate; // For ATTENDANCE_RANGE

    private Integer year; // For ATTENDANCE_MONTHLY_CONSOLIDATION
    private Integer month; // For ATTENDANCE_MONTHLY_CONSOLIDATION

    private String empNo; // Optional: target a single employee
}
