package com.jeevantech.payroll.service.recruitment;

import com.jeevantech.payroll.dto.recruitment.InterviewConfigurationRequestDTO;
import com.jeevantech.payroll.dto.recruitment.InterviewConfigurationResponseDTO;
import com.jeevantech.payroll.entity.recruitment.InterviewConfiguration;
import com.jeevantech.payroll.entity.recruitment.JobApplication;
import com.jeevantech.payroll.entity.recruitment.JobPosting;
import com.jeevantech.payroll.repository.recruitment.InterviewConfigurationRepository;
import com.jeevantech.payroll.repository.recruitment.JobApplicationRepository;
import com.jeevantech.payroll.repository.recruitment.JobPostingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InterviewConfigurationService {

    private final InterviewConfigurationRepository interviewRepository;
    private final JobPostingRepository jobPostingRepository;
    private final JobApplicationRepository jobApplicationRepository;
    private final com.jeevantech.payroll.service.system.EmailService emailService;

    @Transactional
    public InterviewConfigurationResponseDTO createInterviewConfiguration(InterviewConfigurationRequestDTO request) {
        JobPosting jobPosting = jobPostingRepository.findById(request.getJobPostingId())
                .orElseThrow(() -> new RuntimeException("Job Posting not found"));

        InterviewConfiguration config = new InterviewConfiguration();
        config.setName(request.getName());
        config.setDepartmentName(request.getDepartmentName());
        config.setJobTitle(request.getJobTitle());
        config.setApplicantName(request.getApplicantName());
        config.setFromDate(request.getFromDate());
        config.setToDate(request.getToDate());
        config.setFromTime(request.getFromTime());
        config.setToTime(request.getToTime());
        config.setJobPosting(jobPosting);
        config.setNumberOfRounds(request.getNumberOfRounds());
        config.setInterviewers(request.getInterviewers());
        config.setStatus(request.getStatus() != null ? request.getStatus() : "OPEN");

        InterviewConfiguration saved = interviewRepository.save(config);

        if (request.getApplicantIds() != null && !request.getApplicantIds().isEmpty()) {
            List<JobApplication> applications = jobApplicationRepository.findAllById(request.getApplicantIds());
            for (JobApplication app : applications) {
                app.setInterviewConfiguration(saved);
                app.setCurrentRound(1);
                app.setStatus("INTERVIEW_SCHEDULED");

                String jobTitle = app.getJobPosting() != null ? app.getJobPosting().getTitle() : saved.getJobTitle();
                String scheduleInfo = (saved.getFromDate() != null ? saved.getFromDate().toString() : "TBD")
                    + (saved.getFromTime() != null ? " from " + saved.getFromTime() : "")
                    + (saved.getToTime() != null ? " to " + saved.getToTime() : "");

                emailService.sendInterviewAssignedEmail(
                    app.getApplicantEmail(),
                    app.getApplicantName(),
                    jobTitle,
                    saved.getName(),
                    1,
                    scheduleInfo
                );
            }
            jobApplicationRepository.saveAll(applications);
        }

        return mapToDTO(saved);
    }

    public List<InterviewConfigurationResponseDTO> getAllConfigurations() {
        return interviewRepository.findAll().stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }
    
    public List<InterviewConfigurationResponseDTO> getConfigurationsByJobPosting(Long jobPostingId) {
        return interviewRepository.findByJobPostingId(jobPostingId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Transactional
    public InterviewConfigurationResponseDTO updateInterviewConfiguration(Long id, InterviewConfigurationRequestDTO request) {
        InterviewConfiguration config = interviewRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Interview Configuration not found"));

        if (!config.getJobPosting().getId().equals(request.getJobPostingId())) {
             JobPosting jobPosting = jobPostingRepository.findById(request.getJobPostingId())
                .orElseThrow(() -> new RuntimeException("Job Posting not found"));
             config.setJobPosting(jobPosting);
        }

        config.setName(request.getName());
        config.setDepartmentName(request.getDepartmentName());
        config.setJobTitle(request.getJobTitle());
        config.setApplicantName(request.getApplicantName());
        config.setFromDate(request.getFromDate());
        config.setToDate(request.getToDate());
        config.setFromTime(request.getFromTime());
        config.setToTime(request.getToTime());
        
        if (request.getNumberOfRounds() != null && config.getNumberOfRounds() != null 
            && request.getNumberOfRounds() < config.getNumberOfRounds()) {
            boolean hasActiveCandidatesInHigherRounds = jobApplicationRepository
                .existsByInterviewConfigurationIdAndCurrentRoundGreaterThan(id, request.getNumberOfRounds());
            if (hasActiveCandidatesInHigherRounds) {
                throw new RuntimeException("Cannot reduce number of rounds. There are candidates currently in a higher round.");
            }
        }
        
        config.setNumberOfRounds(request.getNumberOfRounds());
        config.setInterviewers(request.getInterviewers());
        if (request.getStatus() != null) {
            config.setStatus(request.getStatus());
        }

        InterviewConfiguration saved = interviewRepository.save(config);
        return mapToDTO(saved);
    }

    @Transactional
    public void deleteInterviewConfiguration(Long id) {
        if (!interviewRepository.existsById(id)) {
            throw new RuntimeException("Interview Configuration not found");
        }
        interviewRepository.deleteById(id);
    }

    private InterviewConfigurationResponseDTO mapToDTO(InterviewConfiguration config) {
        InterviewConfigurationResponseDTO dto = new InterviewConfigurationResponseDTO();
        dto.setId(config.getId());
        dto.setName(config.getName());
        dto.setDepartmentName(config.getDepartmentName());
        dto.setJobTitle(config.getJobTitle());
        dto.setApplicantName(config.getApplicantName());
        dto.setFromDate(config.getFromDate());
        dto.setToDate(config.getToDate());
        dto.setFromTime(config.getFromTime());
        dto.setToTime(config.getToTime());
        dto.setJobPostingId(config.getJobPosting().getId());
        dto.setJobPostingTitle(config.getJobPosting().getTitle());
        dto.setNumberOfRounds(config.getNumberOfRounds());
        dto.setInterviewers(config.getInterviewers());
        dto.setStatus(config.getStatus());
        dto.setCreatedDateTime(config.getCreatedDateTime());
        dto.setUpdatedDateTime(config.getUpdatedDateTime());
        return dto;
    }
}
