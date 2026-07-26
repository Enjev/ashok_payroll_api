package com.jeevantech.payroll.service.recruitment;

import com.jeevantech.payroll.dto.recruitment.ApplicationRemarkRequestDTO;
import com.jeevantech.payroll.dto.recruitment.ApplicationRemarkResponseDTO;
import com.jeevantech.payroll.dto.recruitment.JobApplicationRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobApplicationResponseDTO;
import java.util.List;

public interface JobApplicationService {
    JobApplicationResponseDTO applyForJob(JobApplicationRequestDTO request);
    JobApplicationResponseDTO getApplicationById(Long id);
    List<JobApplicationResponseDTO> getApplicationsByJob(Long jobPostingId);
    List<JobApplicationResponseDTO> getMyApplications(String email);
    List<JobApplicationResponseDTO> getAllApplications();
    ApplicationRemarkResponseDTO addRemark(Long applicationId, ApplicationRemarkRequestDTO request);
    JobApplicationResponseDTO updateApplicationStatus(Long applicationId, String status);
    
    JobApplicationResponseDTO assignInterview(Long applicationId, Long interviewConfigId);
    JobApplicationResponseDTO processInterviewRound(Long applicationId, com.jeevantech.payroll.dto.recruitment.InterviewActionRequestDTO request);
    com.jeevantech.payroll.dto.recruitment.InterviewPipelineDTO getInterviewPipeline();
    void deleteApplication(Long id);
}
