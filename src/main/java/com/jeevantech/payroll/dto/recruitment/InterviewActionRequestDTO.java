package com.jeevantech.payroll.dto.recruitment;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class InterviewActionRequestDTO {

    @NotBlank(message = "Action is required (e.g., PROCEED, REJECT, OFFER, HIRE)")
    private String action;

    @NotBlank(message = "Remarks are required")
    private String remarks;

    private LocalDateTime scheduleDate;
}
