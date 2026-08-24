package com.jeevantech.payroll.service.recruitment.impl;

import com.jeevantech.payroll.dto.recruitment.ApplicationRemarkRequestDTO;
import com.jeevantech.payroll.dto.recruitment.ApplicationRemarkResponseDTO;
import com.jeevantech.payroll.dto.recruitment.JobApplicationRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobApplicationResponseDTO;
import com.jeevantech.payroll.entity.recruitment.ApplicationRemark;
import com.jeevantech.payroll.entity.recruitment.JobApplication;
import com.jeevantech.payroll.entity.recruitment.JobPosting;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.recruitment.ApplicationRemarkRepository;
import com.jeevantech.payroll.repository.recruitment.JobApplicationRepository;
import com.jeevantech.payroll.repository.recruitment.JobPostingRepository;
import com.jeevantech.payroll.repository.recruitment.InterviewConfigurationRepository;
import com.jeevantech.payroll.service.recruitment.JobApplicationService;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.system.NotificationService;
import com.jeevantech.payroll.entity.recruitment.InterviewConfiguration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JobApplicationServiceImpl implements JobApplicationService {

    private final JobApplicationRepository applicationRepository;
    private final JobPostingRepository jobPostingRepository;
    private final ApplicationRemarkRepository remarkRepository;
    private final InterviewConfigurationRepository interviewConfigurationRepository;
    private final NotificationService notificationService;
    private final com.jeevantech.payroll.service.employee.EmpOnboardingService empOnboardingService;
    private final com.jeevantech.payroll.service.system.EmailService emailService;
    private final FileStorageService fileStorageService;

    @Override
    @Transactional
    public JobApplicationResponseDTO applyForJob(JobApplicationRequestDTO request) {
        JobPosting jobPosting = jobPostingRepository.findById(request.getJobPostingId())
                .orElseThrow(() -> new ResourceNotFoundException("Job Posting not found"));

        JobApplication application = new JobApplication();
        application.setJobPosting(jobPosting);
        application.setApplicantName(request.getApplicantName());
        application.setApplicantEmail(request.getApplicantEmail());
        application.setApplicantPhone(request.getApplicantPhone());
        application.setPhotoUrl(request.getPhotoUrl());
        application.setGender(request.getGender());
        application.setDateOfBirth(request.getDateOfBirth());
        application.setMaritalStatus(request.getMaritalStatus());
        application.setNationality(request.getNationality());
        application.setState(request.getState());
        application.setMotherTongue(request.getMotherTongue());
        application.setQualification(request.getQualification());
        application.setExperienceYears(request.getExperienceYears());
        application.setLastDrawnSalary(request.getLastDrawnSalary());
        application.setExpectedSalary(request.getExpectedSalary());
        application.setDateOfApply(request.getDateOfApply() != null ? request.getDateOfApply() : java.time.LocalDate.now());
        application.setResumeUrl(request.getResumeUrl());
        application.setStatus("APPLIED");

        JobApplication saved = applicationRepository.save(application);
        
        notificationService.notifyAdmins(
            "New Job Application",
            "A new application has been received for: " + jobPosting.getTitle(),
            "/recruitment/applications/" + saved.getId()
        );

        emailService.sendApplicationConfirmationEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobPosting.getTitle());
        
        return mapToDTO(saved, true);
    }

    @Override
    public JobApplicationResponseDTO getApplicationById(Long id) {
        JobApplication application = applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job Application not found"));
        return mapToDTO(application, true);
    }

    @Override
    public List<JobApplicationResponseDTO> getApplicationsByJob(Long jobPostingId) {
        return applicationRepository.findByJobPostingId(jobPostingId).stream()
                .map(app -> mapToDTO(app, false))
                .collect(Collectors.toList());
    }

    @Override
    public List<JobApplicationResponseDTO> getMyApplications(String email) {
        return applicationRepository.findByApplicantEmail(email).stream()
                .map(app -> mapToDTO(app, false))
                .collect(Collectors.toList());
    }

    @Override
    public List<JobApplicationResponseDTO> getAllApplications() {
        return applicationRepository.findAll().stream()
                .map(app -> mapToDTO(app, false))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public ApplicationRemarkResponseDTO addRemark(Long applicationId, ApplicationRemarkRequestDTO request) {
        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Job Application not found"));

        ApplicationRemark remark = new ApplicationRemark();
        remark.setJobApplication(application);
        remark.setRemarkText(request.getRemarkText());

        if (request.getStatusUpdatedTo() != null && !request.getStatusUpdatedTo().trim().isEmpty()) {
            remark.setStatusUpdatedTo(request.getStatusUpdatedTo());
            application.setStatus(request.getStatusUpdatedTo());
            applicationRepository.save(application);
        }

        ApplicationRemark saved = remarkRepository.save(remark);

        if (request.getStatusUpdatedTo() != null && !request.getStatusUpdatedTo().trim().isEmpty()) {
            String status = request.getStatusUpdatedTo().toUpperCase();
            String jobTitle = application.getJobPosting() != null ? application.getJobPosting().getTitle() : "Position";
            if ("INTERVIEW_COMPLETED".equals(status)) {
                emailService.sendInterviewCompletedEmail(application.getApplicantEmail(), application.getApplicantName(), jobTitle);
            } else if ("HIRED".equals(status) || "SELECTED".equals(status)) {
                emailService.sendHiredSelectedEmail(application.getApplicantEmail(), application.getApplicantName(), jobTitle, null);
            } else if ("OFFERED".equals(status)) {
                emailService.sendJobOfferEmail(application.getApplicantEmail(), application.getApplicantName(), jobTitle, "As per offer details", null);
            } else {
                emailService.sendApplicantStatusUpdateEmail(application.getApplicantEmail(), application.getApplicantName(), jobTitle, request.getStatusUpdatedTo(), request.getRemarkText());
            }
        }

        return mapRemarkToDTO(saved);
    }

    @Override
    @Transactional
    public JobApplicationResponseDTO updateApplicationStatus(Long applicationId, String status) {
        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Job Application not found"));
        application.setStatus(status);
        
        // Optionally create a remark for status update tracking
        ApplicationRemark remark = new ApplicationRemark();
        remark.setJobApplication(application);
        remark.setRemarkText("Status updated to: " + status);
        remark.setStatusUpdatedTo(status);
        remarkRepository.save(remark);

        JobApplication saved = applicationRepository.save(application);
        String jobTitle = saved.getJobPosting() != null ? saved.getJobPosting().getTitle() : "Position";
        String normStatus = (status != null ? status : "").toUpperCase();

        if ("INTERVIEW_COMPLETED".equals(normStatus)) {
            emailService.sendInterviewCompletedEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobTitle);
        } else if ("HIRED".equals(normStatus) || "SELECTED".equals(normStatus)) {
            emailService.sendHiredSelectedEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobTitle, null);
        } else if ("OFFERED".equals(normStatus)) {
            emailService.sendJobOfferEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobTitle, "As per offer details", null);
        } else {
            emailService.sendApplicantStatusUpdateEmail(
                saved.getApplicantEmail(),
                saved.getApplicantName(),
                jobTitle,
                status,
                "Status updated to: " + status
            );
        }
        return mapToDTO(saved, true);
    }

    @Override
    @Transactional
    public JobApplicationResponseDTO assignInterview(Long applicationId, Long interviewConfigId) {
        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Job Application not found"));

        InterviewConfiguration config = interviewConfigurationRepository.findById(interviewConfigId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview Configuration not found"));

        boolean isReassignment = application.getInterviewConfiguration() != null;
        application.setInterviewConfiguration(config);
        application.setCurrentRound(1);
        application.setStatus("ROUND_1");

        ApplicationRemark remark = new ApplicationRemark();
        remark.setJobApplication(application);
        remark.setRemarkText((isReassignment ? "Re-assigned" : "Assigned") + " to interview: " + config.getName() + " - Proceeding to Round 1");
        remark.setStatusUpdatedTo("ROUND_1");
        remark.setInterviewRound(1);
        remarkRepository.save(remark);

        JobApplication saved = applicationRepository.save(application);
        String jobTitle = saved.getJobPosting() != null ? saved.getJobPosting().getTitle() : "Position";

        emailService.sendInterviewAssignedEmail(
            saved.getApplicantEmail(),
            saved.getApplicantName(),
            jobTitle,
            config.getName(),
            1,
            saved.getInterviewScheduleDate() != null ? saved.getInterviewScheduleDate().toString() : (config.getFromDate() != null ? config.getFromDate().toString() : null)
        );
        return mapToDTO(saved, true);
    }

    @Override
    @Transactional
    public JobApplicationResponseDTO processInterviewRound(Long applicationId, com.jeevantech.payroll.dto.recruitment.InterviewActionRequestDTO request) {
        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Job Application not found"));

        if (application.getInterviewConfiguration() == null) {
            throw new RuntimeException("Application is not assigned to any interview");
        }

        int currentRound = application.getCurrentRound() != null ? application.getCurrentRound() : 1;
        String action = request.getAction().toUpperCase();
        
        ApplicationRemark remark = new ApplicationRemark();
        remark.setJobApplication(application);
        remark.setRemarkText(request.getRemarks());
        remark.setInterviewRound(currentRound);

        if ("PROCEED".equals(action)) {
            int maxRounds = application.getInterviewConfiguration().getNumberOfRounds();
            if (currentRound >= maxRounds) {
                application.setStatus("INTERVIEW_COMPLETED");
                remark.setStatusUpdatedTo("INTERVIEW_COMPLETED");
            } else {
                currentRound++;
                application.setCurrentRound(currentRound);
                application.setStatus("ROUND_" + currentRound);
                remark.setStatusUpdatedTo("ROUND_" + currentRound);
            }
        } else if ("REJECT".equals(action)) {
            application.setStatus("REJECTED");
            remark.setStatusUpdatedTo("REJECTED");
        } else if ("OFFER".equals(action)) {
            application.setStatus("OFFERED");
            remark.setStatusUpdatedTo("OFFERED");
        } else if ("HIRE".equals(action)) {
            application.setStatus("HIRED");
            remark.setStatusUpdatedTo("HIRED");
            // Auto-create a DRAFT employee in payroll from this application
            empOnboardingService.createDraftFromApplication(application);
        } else {
            throw new RuntimeException("Invalid action: " + action);
        }

        if (request.getScheduleDate() != null) {
             application.setInterviewScheduleDate(request.getScheduleDate());
        }

        remarkRepository.save(remark);
        JobApplication saved = applicationRepository.save(application);
        String jobTitle = saved.getJobPosting() != null ? saved.getJobPosting().getTitle() : "Position";
        String status = saved.getStatus();

        if ("INTERVIEW_COMPLETED".equals(status)) {
            emailService.sendInterviewCompletedEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobTitle);
        } else if ("HIRED".equals(status)) {
            emailService.sendHiredSelectedEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobTitle, null);
        } else if ("OFFERED".equals(status)) {
            emailService.sendJobOfferEmail(saved.getApplicantEmail(), saved.getApplicantName(), jobTitle, "As per offer details", null);
        } else if (status != null && status.startsWith("ROUND_")) {
            emailService.sendInterviewAssignedEmail(
                saved.getApplicantEmail(),
                saved.getApplicantName(),
                jobTitle,
                application.getInterviewConfiguration() != null ? application.getInterviewConfiguration().getName() : "Interview",
                saved.getCurrentRound(),
                saved.getInterviewScheduleDate() != null ? saved.getInterviewScheduleDate().toString() : null
            );
        } else {
            emailService.sendApplicantStatusUpdateEmail(
                saved.getApplicantEmail(),
                saved.getApplicantName(),
                jobTitle,
                status,
                request.getRemarks()
            );
        }
        return mapToDTO(saved, true);
    }

    @Override
    public com.jeevantech.payroll.dto.recruitment.InterviewPipelineDTO getInterviewPipeline() {
        List<JobApplicationResponseDTO> scheduled = applicationRepository.findByInterviewConfigurationIsNotNullAndInterviewScheduleDateIsNotNullAndStatusStartingWith("ROUND_")
                .stream().map(app -> mapToDTO(app, false)).collect(Collectors.toList());

        List<JobApplicationResponseDTO> pending = applicationRepository.findByInterviewConfigurationIsNotNullAndInterviewScheduleDateIsNullAndStatusStartingWith("ROUND_")
                .stream().map(app -> mapToDTO(app, false)).collect(Collectors.toList());

        List<JobApplicationResponseDTO> completed = applicationRepository.findByStatusIn(java.util.Arrays.asList("OFFERED", "HIRED", "REJECTED", "INTERVIEW_COMPLETED"))
                .stream().map(app -> mapToDTO(app, false)).collect(Collectors.toList());

        return com.jeevantech.payroll.dto.recruitment.InterviewPipelineDTO.builder()
                .scheduledInterviews(scheduled)
                .pendingInterviews(pending)
                .completedInterviews(completed)
                .build();
    }

    private JobApplicationResponseDTO mapToDTO(JobApplication entity, boolean includeRemarks) {
        JobApplicationResponseDTO dto = new JobApplicationResponseDTO();
        dto.setId(entity.getId());
        dto.setJobPostingId(entity.getJobPosting().getId());
        dto.setJobPostingTitle(entity.getJobPosting().getTitle());
        dto.setApplicantName(entity.getApplicantName());
        dto.setApplicantEmail(entity.getApplicantEmail());
        dto.setApplicantPhone(entity.getApplicantPhone());
        dto.setPhotoUrl(fileStorageService.toPresignedUrl(entity.getPhotoUrl()));
        dto.setGender(entity.getGender());
        dto.setDateOfBirth(entity.getDateOfBirth());
        dto.setMaritalStatus(entity.getMaritalStatus());
        dto.setNationality(entity.getNationality());
        dto.setState(entity.getState());
        dto.setMotherTongue(entity.getMotherTongue());
        dto.setQualification(entity.getQualification());
        dto.setExperienceYears(entity.getExperienceYears());
        dto.setLastDrawnSalary(entity.getLastDrawnSalary());
        dto.setExpectedSalary(entity.getExpectedSalary());
        dto.setDateOfApply(entity.getDateOfApply());
        dto.setResumeUrl(fileStorageService.toPresignedUrl(entity.getResumeUrl()));
        dto.setStatus(entity.getStatus());
        dto.setCreatedDateTime(entity.getCreatedDateTime());
        
        if (entity.getInterviewConfiguration() != null) {
            dto.setInterviewConfigurationId(entity.getInterviewConfiguration().getId());
        }
        dto.setCurrentRound(entity.getCurrentRound());
        dto.setInterviewScheduleDate(entity.getInterviewScheduleDate());
        
        if (includeRemarks) {
            List<ApplicationRemarkResponseDTO> remarks = remarkRepository.findByJobApplicationIdOrderByCreatedDateTimeDesc(entity.getId())
                    .stream().map(this::mapRemarkToDTO).collect(Collectors.toList());
            dto.setRemarks(remarks);
        }
        
        return dto;
    }

    private ApplicationRemarkResponseDTO mapRemarkToDTO(ApplicationRemark entity) {
        ApplicationRemarkResponseDTO dto = new ApplicationRemarkResponseDTO();
        dto.setId(entity.getId());
        dto.setApplicationId(entity.getJobApplication().getId());
        dto.setRemarkText(entity.getRemarkText());
        dto.setStatusUpdatedTo(entity.getStatusUpdatedTo());
        dto.setCreatedBy(entity.getCreatedBy());
        dto.setCreatedDateTime(entity.getCreatedDateTime());
        dto.setInterviewRound(entity.getInterviewRound());
        return dto;
    }

    @Override
    public void deleteApplication(Long id) {
        JobApplication application = applicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Application not found with id: " + id));
        applicationRepository.delete(application);
    }
}
