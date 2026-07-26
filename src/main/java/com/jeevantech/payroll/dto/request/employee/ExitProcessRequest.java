package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

@Data
public class ExitProcessRequest {
    
    @NotNull(message = "Last working day is required")
    private LocalDate lastWorkingDay;

    @NotBlank(message = "Reason for exit is required")
    private String reasonForExit;

    private String otherReason;

    @NotBlank(message = "Personal email address is required")
    @Email(message = "Please provide a valid email address")
    private String personalEmailAddress;

    private String notes;

    private String resignationLetter;
}
