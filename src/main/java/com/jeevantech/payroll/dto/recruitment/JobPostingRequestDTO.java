package com.jeevantech.payroll.dto.recruitment;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class JobPostingRequestDTO {
    @NotBlank(message = "Title is required")
    private String title;

    @NotBlank(message = "Description is required")
    private String description;

    private String requirements;
    private String location;
    private String status;
    private String clientName;
    private String accountManager;
    private String dateOpened;
    private String jobType;
    private String workExperience;
    private String requiredSkills;
    private Integer numberOfVacancies;
    private String effectiveFrom;
    private String effectiveTo;
}
