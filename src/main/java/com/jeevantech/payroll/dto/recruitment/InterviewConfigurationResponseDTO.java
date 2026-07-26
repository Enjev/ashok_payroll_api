package com.jeevantech.payroll.dto.recruitment;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class InterviewConfigurationResponseDTO {

    private Long id;
    private String name;
    private String departmentName;
    private String jobTitle;
    private String applicantName;
    private LocalDate fromDate;
    private LocalDate toDate;
    private String fromTime;
    private String toTime;
    private Long jobPostingId;
    private String jobPostingTitle;
    private Integer numberOfRounds;
    private List<String> interviewers;
    private String status;
    private LocalDateTime createdDateTime;
    private LocalDateTime updatedDateTime;
}
