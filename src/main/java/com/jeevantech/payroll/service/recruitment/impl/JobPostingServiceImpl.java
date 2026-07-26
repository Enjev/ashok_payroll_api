package com.jeevantech.payroll.service.recruitment.impl;

import com.jeevantech.payroll.dto.recruitment.JobPostingRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobPostingResponseDTO;
import com.jeevantech.payroll.entity.recruitment.JobPosting;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.recruitment.JobPostingRepository;
import com.jeevantech.payroll.service.recruitment.JobPostingService;
import com.jeevantech.payroll.service.system.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class JobPostingServiceImpl implements JobPostingService {
    private final JobPostingRepository jobPostingRepository;
    private final com.jeevantech.payroll.repository.recruitment.JobApplicationRepository jobApplicationRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public JobPostingResponseDTO createJobPosting(JobPostingRequestDTO request) {
        JobPosting jobPosting = new JobPosting();
        mapToEntity(request, jobPosting);
        if (request.getStatus() == null || request.getStatus().trim().isEmpty()) {
            jobPosting.setStatus("OPEN");
        }
        JobPosting saved = jobPostingRepository.save(jobPosting);
        
        notificationService.notifyAdmins(
            "New Job Posted: " + saved.getTitle(),
            "A new job has been posted for " + saved.getTitle() + " at " + saved.getLocation(),
            "/recruitment/jobs/" + saved.getId()
        );
        
        return mapToDTO(saved);
    }

    @Override
    @Transactional
    public JobPostingResponseDTO updateJobPosting(Long id, JobPostingRequestDTO request) {
        JobPosting jobPosting = jobPostingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job Posting not found"));
        mapToEntity(request, jobPosting);
        JobPosting saved = jobPostingRepository.save(jobPosting);
        return mapToDTO(saved);
    }

    @Override
    @Transactional
    public void deleteJobPosting(Long id) {
        JobPosting jobPosting = jobPostingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job Posting not found"));
        jobPostingRepository.delete(jobPosting);
    }

    @Override
    public JobPostingResponseDTO getJobPostingById(Long id) {
        JobPosting jobPosting = jobPostingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job Posting not found"));
        return mapToDTO(jobPosting);
    }

    @Override
    public List<JobPostingResponseDTO> getAllJobPostings() {
        Map<Long, Long> countsMap = getApplicationCountsMap();
        return jobPostingRepository.findAll().stream()
                .map(job -> mapToDTO(job, countsMap.getOrDefault(job.getId(), 0L)))
                .collect(Collectors.toList());
    }

    @Override
    public List<JobPostingResponseDTO> getActiveJobPostings() {
        Map<Long, Long> countsMap = getApplicationCountsMap();
        return jobPostingRepository.findByStatusIn(java.util.Arrays.asList("OPEN", "ACTIVE")).stream()
                .map(job -> mapToDTO(job, countsMap.getOrDefault(job.getId(), 0L)))
                .collect(Collectors.toList());
    }

    private Map<Long, Long> getApplicationCountsMap() {
        List<Object[]> counts = jobApplicationRepository.countApplicationsGroupedByJob();
        Map<Long, Long> map = new java.util.HashMap<>();
        for (Object[] row : counts) {
            if (row[0] != null && row[1] != null) {
                map.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
            }
        }
        return map;
    }

    private void mapToEntity(JobPostingRequestDTO request, JobPosting entity) {
        entity.setTitle(request.getTitle());
        entity.setDescription(request.getDescription());
        entity.setRequirements(request.getRequirements());
        entity.setLocation(request.getLocation());
        entity.setClientName(request.getClientName());
        entity.setAccountManager(request.getAccountManager());
        entity.setDateOpened(request.getDateOpened());
        entity.setJobType(request.getJobType());
        entity.setWorkExperience(request.getWorkExperience());
        entity.setRequiredSkills(request.getRequiredSkills());
        entity.setNumberOfVacancies(request.getNumberOfVacancies());
        entity.setEffectiveFrom(request.getEffectiveFrom());
        entity.setEffectiveTo(request.getEffectiveTo());
        if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
            entity.setStatus(request.getStatus());
        }
    }

    private JobPostingResponseDTO mapToDTO(JobPosting entity) {
        long count = jobApplicationRepository.countByJobPostingId(entity.getId());
        return mapToDTO(entity, count);
    }

    private JobPostingResponseDTO mapToDTO(JobPosting entity, long applicantCount) {
        JobPostingResponseDTO dto = new JobPostingResponseDTO();
        dto.setId(entity.getId());
        dto.setTitle(entity.getTitle());
        dto.setDescription(entity.getDescription());
        dto.setRequirements(entity.getRequirements());
        dto.setLocation(entity.getLocation());
        dto.setStatus(entity.getStatus());
        dto.setCreatedDateTime(entity.getCreatedDateTime());
        dto.setUpdatedDateTime(entity.getUpdatedDateTime());
        dto.setApplicantCount((int) applicantCount);
        dto.setClientName(entity.getClientName());
        dto.setAccountManager(entity.getAccountManager());
        dto.setDateOpened(entity.getDateOpened());
        dto.setJobType(entity.getJobType());
        dto.setWorkExperience(entity.getWorkExperience());
        dto.setRequiredSkills(entity.getRequiredSkills());
        dto.setNumberOfVacancies(entity.getNumberOfVacancies());
        dto.setEffectiveFrom(entity.getEffectiveFrom());
        dto.setEffectiveTo(entity.getEffectiveTo());
        return dto;
    }
}
