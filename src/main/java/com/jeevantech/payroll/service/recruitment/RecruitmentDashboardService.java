package com.jeevantech.payroll.service.recruitment;

import com.jeevantech.payroll.dto.recruitment.RecruitmentDashboardDTO;
import com.jeevantech.payroll.repository.recruitment.JobApplicationRepository;
import com.jeevantech.payroll.repository.recruitment.JobPostingRepository;
import com.jeevantech.payroll.repository.recruitment.InterviewConfigurationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;

@Service
@RequiredArgsConstructor
public class RecruitmentDashboardService {

    private final JobPostingRepository jobPostingRepository;
    private final JobApplicationRepository jobApplicationRepository;
    private final InterviewConfigurationRepository interviewConfigurationRepository;

    public RecruitmentDashboardDTO getDashboardOverview() {
        long activeJobs = jobPostingRepository.countByStatusIn(Arrays.asList("OPEN", "ACTIVE"));
        long totalApplicants = jobApplicationRepository.count();
        long interviews = interviewConfigurationRepository.count();
        long submissions = jobApplicationRepository.countByStatus("APPLIED");
        long offers = jobApplicationRepository.countByStatus("OFFERED");
        long hires = jobApplicationRepository.countByStatus("HIRED");

        return RecruitmentDashboardDTO.builder()
                .activeJobs(activeJobs)
                .applicants(totalApplicants)
                .interviews(interviews)
                .submissions(submissions)
                .offers(offers)
                .hires(hires)
                .build();
    }
}
