package com.jeevantech.payroll.dto.recruitment;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class JobPostingResponseDTO {
    private Long id;
    private String title;
    private String description;
    private String requirements;
    private String location;
    private String status;
    private LocalDateTime createdDateTime;
    private LocalDateTime updatedDateTime;
    private Integer applicantCount;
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
