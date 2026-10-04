package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Starting a task team: who, doing what, from when. Ratings, remarks and end time come at completion. */
@Data
public class TaskAssignmentRequest {

    @NotNull(message = "Date is required")
    private LocalDate date;

    private Long divisionId;
    private Long departmentId;

    /** Optional: machines the work is done on. */
    private List<Integer> machineIds;

    @NotEmpty(message = "Select at least one task")
    private List<Integer> taskIds;

    @NotNull(message = "Estimated hours is required")
    @DecimalMin(value = "0.01", message = "Estimated hours must be greater than 0")
    @DecimalMax(value = "24.0", message = "Estimated hours cannot exceed 24")
    private BigDecimal estimatedHours;

    @NotNull(message = "Start time is required")
    private LocalTime startTime;

    @NotEmpty(message = "Select at least one employee")
    @Valid
    private List<Member> members;

    @Data
    public static class Member {
        @NotBlank(message = "Employee number is required")
        private String empNo;

        private BigDecimal shiftWorkingHours;
    }
}
