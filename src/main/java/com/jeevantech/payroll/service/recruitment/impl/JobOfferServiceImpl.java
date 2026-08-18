package com.jeevantech.payroll.service.recruitment.impl;

import com.jeevantech.payroll.dto.recruitment.JobOfferRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobOfferResponseDTO;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.recruitment.JobApplication;
import com.jeevantech.payroll.entity.recruitment.JobOffer;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.recruitment.JobApplicationRepository;
import com.jeevantech.payroll.repository.recruitment.JobOfferRepository;
import com.jeevantech.payroll.service.recruitment.JobOfferService;
import com.jeevantech.payroll.service.storage.FileStorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobOfferServiceImpl implements JobOfferService {

    private final JobOfferRepository jobOfferRepository;
    private final JobApplicationRepository jobApplicationRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final com.jeevantech.payroll.service.system.EmailService emailService;
    private final FileStorageService fileStorageService;

    public JobOfferServiceImpl(JobOfferRepository jobOfferRepository,
                               JobApplicationRepository jobApplicationRepository,
                               MasterCommonLookupRepository lookupRepository,
                               com.jeevantech.payroll.service.system.EmailService emailService,
                               FileStorageService fileStorageService) {
        this.jobOfferRepository = jobOfferRepository;
        this.jobApplicationRepository = jobApplicationRepository;
        this.lookupRepository = lookupRepository;
        this.emailService = emailService;
        this.fileStorageService = fileStorageService;
    }

    @Override
    @Transactional
    public JobOfferResponseDTO createOrUpdateOffer(Long applicationId, JobOfferRequestDTO request, String username) {
        JobApplication application = jobApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new RuntimeException("Application not found"));

        JobOffer offer = jobOfferRepository.findByJobApplicationId(applicationId)
                .orElse(new JobOffer());

        offer.setJobApplication(application);
        offer.setOfferedSalary(request.getOfferedSalary());
        offer.setJoiningDate(request.getJoiningDate());

        // Resolve FK lookups from IDs
        offer.setDesignation(resolveLookup(request.getDesignationId()));
        offer.setDivision(resolveLookup(request.getDivisionId()));
        offer.setDepartment(resolveLookup(request.getDepartmentId()));
        offer.setCategory(resolveLookup(request.getCategoryId()));

        offer.setPf(request.getPf() != null ? request.getPf() : false);
        offer.setPfDetails(request.getPfDetails());
        offer.setEsi(request.getEsi() != null ? request.getEsi() : false);
        offer.setEsiDetails(request.getEsiDetails());
        offer.setVoluntaryPfPercentage(request.getVoluntaryPfPercentage());
        offer.setTravel(request.getTravel() != null ? request.getTravel() : false);
        offer.setTravelDetails(request.getTravelDetails());
        offer.setFood(request.getFood() != null ? request.getFood() : false);
        offer.setFoodDetails(request.getFoodDetails());
        offer.setResidence(request.getResidence() != null ? request.getResidence() : false);
        offer.setResidenceDetails(request.getResidenceDetails());
        offer.setBonus(request.getBonus() != null ? request.getBonus() : false);
        offer.setBonusDetails(request.getBonusDetails());
        offer.setGratuity(request.getGratuity() != null ? request.getGratuity() : false);
        offer.setGratuityDetails(request.getGratuityDetails());
        offer.setEarnedLeave(request.getEarnedLeave() != null ? request.getEarnedLeave() : false);
        offer.setEarnedLeaveDetails(request.getEarnedLeaveDetails());
        offer.setCasualLeave(request.getCasualLeave() != null ? request.getCasualLeave() : false);
        offer.setCasualLeaveDetails(request.getCasualLeaveDetails());
        offer.setInsurance(request.getInsurance() != null ? request.getInsurance() : false);
        offer.setInsuranceDetails(request.getInsuranceDetails());

        if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
            offer.setStatus(request.getStatus());
        } else if (offer.getStatus() == null || offer.getStatus().trim().isEmpty()) {
            offer.setStatus("OFFERED");
        }

        if (request.getOfferLetterUrl() != null) {
            offer.setOfferLetterUrl(request.getOfferLetterUrl());
        }

        if (offer.getId() == null) {
            offer.setCreatedBy(username != null ? username : "HR");
        }
        offer.setUpdatedBy(username != null ? username : "HR");

        offer = jobOfferRepository.save(offer);

        // Update application status to OFFERED if it's a new offer
        if (application.getStatus() != null && !application.getStatus().equals("OFFERED")) {
            application.setStatus("OFFERED");
            jobApplicationRepository.save(application);
        }

        try {
            emailService.sendJobOfferEmail(
                application.getApplicantEmail(),
                application.getApplicantName(),
                application.getJobPosting() != null ? application.getJobPosting().getTitle()
                        : (offer.getDesignation() != null ? offer.getDesignation().getLookupValue() : "Position"),
                offer.getOfferedSalary() != null ? offer.getOfferedSalary().toString() : "As agreed",
                offer.getJoiningDate() != null ? offer.getJoiningDate().toString() : "To be finalized"
            );
        } catch (Exception ex) {
            org.slf4j.LoggerFactory.getLogger(JobOfferServiceImpl.class).warn("Could not send offer email: {}", ex.getMessage());
        }

        return mapToDTO(offer);
    }

    @Override
    public JobOfferResponseDTO getOfferByApplicationId(Long applicationId) {
        JobOffer offer = jobOfferRepository.findByJobApplicationId(applicationId)
                .orElseThrow(() -> new RuntimeException("Offer not found for application id: " + applicationId));
        return mapToDTO(offer);
    }

    // --- helpers ---

    private MasterCommonLookup resolveLookup(Integer id) {
        if (id == null) return null;
        return lookupRepository.findById(id).orElse(null);
    }

    private Integer lookupId(MasterCommonLookup lookup) {
        return lookup != null ? lookup.getLookupId() : null;
    }

    private String lookupValue(MasterCommonLookup lookup) {
        return lookup != null ? lookup.getLookupValue() : null;
    }

    private JobOfferResponseDTO mapToDTO(JobOffer entity) {
        JobOfferResponseDTO dto = new JobOfferResponseDTO();
        dto.setId(entity.getId());
        dto.setApplicationId(entity.getJobApplication().getId());
        dto.setOfferedSalary(entity.getOfferedSalary());
        dto.setJoiningDate(entity.getJoiningDate());

        dto.setDesignationId(lookupId(entity.getDesignation()));
        dto.setDesignationValue(lookupValue(entity.getDesignation()));
        dto.setDivisionId(lookupId(entity.getDivision()));
        dto.setDivisionValue(lookupValue(entity.getDivision()));
        dto.setDepartmentId(lookupId(entity.getDepartment()));
        dto.setDepartmentValue(lookupValue(entity.getDepartment()));
        dto.setCategoryId(lookupId(entity.getCategory()));
        dto.setCategoryValue(lookupValue(entity.getCategory()));

        dto.setPf(entity.getPf());
        dto.setPfDetails(entity.getPfDetails());
        dto.setEsi(entity.getEsi());
        dto.setEsiDetails(entity.getEsiDetails());
        dto.setVoluntaryPfPercentage(entity.getVoluntaryPfPercentage());
        dto.setTravel(entity.getTravel());
        dto.setTravelDetails(entity.getTravelDetails());
        dto.setFood(entity.getFood());
        dto.setFoodDetails(entity.getFoodDetails());
        dto.setResidence(entity.getResidence());
        dto.setResidenceDetails(entity.getResidenceDetails());
        dto.setBonus(entity.getBonus());
        dto.setBonusDetails(entity.getBonusDetails());
        dto.setGratuity(entity.getGratuity());
        dto.setGratuityDetails(entity.getGratuityDetails());
        dto.setEarnedLeave(entity.getEarnedLeave());
        dto.setEarnedLeaveDetails(entity.getEarnedLeaveDetails());
        dto.setCasualLeave(entity.getCasualLeave());
        dto.setCasualLeaveDetails(entity.getCasualLeaveDetails());
        dto.setInsurance(entity.getInsurance());
        dto.setInsuranceDetails(entity.getInsuranceDetails());

        dto.setStatus(entity.getStatus());
        dto.setOfferLetterUrl(fileStorageService.toPresignedUrl(entity.getOfferLetterUrl()));
        dto.setCreatedDateTime(entity.getCreatedDateTime());
        return dto;
    }
}

