package com.jeevantech.payroll.dto.recruitment;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class JobApplicationRequestDTO {
    @NotNull(message = "Job Posting ID is required")
    private Long jobPostingId;

    @NotBlank(message = "Applicant Name is required")
    private String applicantName;

    @NotBlank(message = "Applicant Email is required")
    @Email(message = "Valid email is required")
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
}
