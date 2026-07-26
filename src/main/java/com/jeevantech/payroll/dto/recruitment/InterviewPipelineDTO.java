package com.jeevantech.payroll.dto.recruitment;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class InterviewPipelineDTO {
    private List<JobApplicationResponseDTO> scheduledInterviews;
    private List<JobApplicationResponseDTO> pendingInterviews;
    private List<JobApplicationResponseDTO> completedInterviews;
}
