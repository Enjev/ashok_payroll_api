package com.jeevantech.payroll.dto.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PerformanceLogDTO {
    private Long id;
    private String empNo;
    private String empName; // Extracted from employee relation
    private String managerEmpNo;
    private String logType; // "MERIT" or "DEMERIT"
    private String title;
    private String description;
    private LocalDate logDate;
    private String imageUrl;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
