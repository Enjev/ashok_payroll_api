package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/** Completing a started task team: when it ended, how it went, and how each person did. */
@Data
public class TaskCompletionRequest {

    @NotNull(message = "End time is required")
    private LocalTime endTime;

    @DecimalMin(value = "0.0", message = "Team rating must be between 0 and 10")
    @DecimalMax(value = "10.0", message = "Team rating must be between 0 and 10")
    private BigDecimal teamRating;

    @Size(max = 500, message = "Remarks cannot exceed 500 characters")
    private String remarks;

    @Valid
    private List<MemberRating> memberRatings;

    @Data
    public static class MemberRating {
        @NotBlank(message = "Employee number is required")
        private String empNo;

        @DecimalMin(value = "0.0", message = "Rating must be between 0 and 10")
        @DecimalMax(value = "10.0", message = "Rating must be between 0 and 10")
        private BigDecimal rating;
    }
}
