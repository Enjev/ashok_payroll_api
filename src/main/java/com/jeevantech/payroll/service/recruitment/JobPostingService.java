package com.jeevantech.payroll.service.recruitment;

import com.jeevantech.payroll.dto.recruitment.JobPostingRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobPostingResponseDTO;
import java.util.List;

public interface JobPostingService {
    JobPostingResponseDTO createJobPosting(JobPostingRequestDTO request);
    JobPostingResponseDTO updateJobPosting(Long id, JobPostingRequestDTO request);
    void deleteJobPosting(Long id);
    JobPostingResponseDTO getJobPostingById(Long id);
    List<JobPostingResponseDTO> getAllJobPostings();
    List<JobPostingResponseDTO> getActiveJobPostings();
}
