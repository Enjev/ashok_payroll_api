package com.jeevantech.payroll.dto.recruitment;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class JobApplicationResponseDTO {
    private Long id;
    private Long jobPostingId;
    private String jobPostingTitle;
    private String applicantName;
    private String applicantEmail;
    private String applicantPhone;
    
    private String photoUrl;
    private String gender;
    private java.time.LocalDate dateOfBirth;
    private String maritalStatus;
    private String nationality;
    private String state;
    private String motherTongue;
    private String qualification;
    private String experienceYears;
    private String lastDrawnSalary;
    private String expectedSalary;
    private java.time.LocalDate dateOfApply;

    private String resumeUrl;
    private String status;

    private Long interviewConfigurationId;
    private Integer currentRound;
    private LocalDateTime interviewScheduleDate;

    private LocalDateTime createdDateTime;
    private List<ApplicationRemarkResponseDTO> remarks;
}
