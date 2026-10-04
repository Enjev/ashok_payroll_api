package com.jeevantech.payroll.dto.employee;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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

    @NotBlank(message = "Employee number is required")
    @Size(max = 20, message = "Employee number cannot exceed 20 characters")
    private String empNo;

    private String empName; // Extracted from employee relation
    private String managerEmpNo;

    @NotBlank(message = "Log type is required")
    @Pattern(regexp = "MERIT|DEMERIT", message = "Log type must be either 'MERIT' or 'DEMERIT'")
    private String logType; // "MERIT" or "DEMERIT"

    @NotBlank(message = "Title is required")
    @Size(max = 255, message = "Title cannot exceed 255 characters")
    private String title;

    @Size(max = 1000, message = "Description cannot exceed 1000 characters")
    private String description;

    @NotNull(message = "Log date is required")
    private LocalDate logDate;

    private String imageUrl;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
