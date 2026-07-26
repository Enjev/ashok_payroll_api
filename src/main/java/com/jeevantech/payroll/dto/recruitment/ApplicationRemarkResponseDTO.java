package com.jeevantech.payroll.dto.recruitment;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ApplicationRemarkResponseDTO {
    private Long id;
    private Long applicationId;
    private String remarkText;
    private String statusUpdatedTo;
    private String createdBy;
    private LocalDateTime createdDateTime;
    private Integer interviewRound;
}
