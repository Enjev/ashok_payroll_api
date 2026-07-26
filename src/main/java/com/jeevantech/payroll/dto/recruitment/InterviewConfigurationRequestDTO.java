package com.jeevantech.payroll.dto.recruitment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class InterviewConfigurationRequestDTO {

    @NotBlank(message = "Name is required")
    private String name;

    private String departmentName;

    private String jobTitle;

    private String applicantName;

    @NotNull(message = "From Date is required")
    private LocalDate fromDate;

    private LocalDate toDate;

    private String fromTime;

    private String toTime;

    @NotNull(message = "Job Posting ID is required")
    private Long jobPostingId;

    @NotNull(message = "Number of rounds is required")
    private Integer numberOfRounds;

    private List<String> interviewers;
    
    private List<Long> applicantIds;

    private String status = "OPEN";
}
