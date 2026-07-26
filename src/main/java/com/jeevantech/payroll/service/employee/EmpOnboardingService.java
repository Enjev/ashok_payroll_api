package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.recruitment.JobApplication;
import com.jeevantech.payroll.entity.recruitment.JobOffer;
import com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.recruitment.JobOfferRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Service responsible for onboarding a hired candidate into payroll as a DRAFT employee.
 * Called automatically when a JobApplication is marked HIRED in the recruitment module.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmpOnboardingService {

    private final EmpMasterRepository empMasterRepository;
    private final EmpJobDetailRepository jobDetailRepository;
    private final EmpBenefitDetailRepository benefitDetailRepository;
    private final JobOfferRepository jobOfferRepository;

    /**
     * Creates a DRAFT EmpMaster from a HIRED JobApplication.
     * Idempotent: will skip creation if a DRAFT already exists for this application.
     *
     * @param application the hired job application
     */
    @Transactional
    public void createDraftFromApplication(JobApplication application) {
        String draftEmpNo = "DRFT" + String.format("%04d", application.getId());

        // Idempotency guard: skip if already created
        if (empMasterRepository.existsByEmpNo(draftEmpNo)) {
            log.info("Draft employee already exists for application {}, skipping creation.", application.getId());
            return;
        }

        log.info("Creating DRAFT employee for hired application: {}", application.getId());

        // --- Parse name ---
        String applicantName = application.getApplicantName() != null ? application.getApplicantName().trim() : "";
        String firstName = applicantName;
        String lastName = "";
        if (applicantName.contains(" ")) {
            int lastSpace = applicantName.lastIndexOf(' ');
            firstName = applicantName.substring(0, lastSpace).trim();
            lastName = applicantName.substring(lastSpace + 1).trim();
        }

        // --- Create EmpMaster ---
        EmpMaster draft = EmpMaster.builder()
                .empNo(draftEmpNo)
                .empName(applicantName)
                .firstName(firstName)
                .lastName(lastName)
                .gender(application.getGender())
                .dob(application.getDateOfBirth())
                .maritalStatus(application.getMaritalStatus())
                .status("DRAFT")
                .photo(application.getPhotoUrl())
                .build();

        draft = empMasterRepository.save(draft);
        log.info("DRAFT EmpMaster created: {}", draftEmpNo);

        // --- Create EmpJobDetail from JobOffer ---
        Optional<JobOffer> offerOpt = jobOfferRepository.findByJobApplicationId(application.getId());

        EmpJobDetail jobDetail = EmpJobDetail.builder()
                .employee(draft)
                .dateOfJoining(offerOpt.map(JobOffer::getJoiningDate).orElse(null))
                .ctc(offerOpt.map(JobOffer::getOfferedSalary).orElse(null))
                .designation(offerOpt.map(JobOffer::getDesignation).orElse(null))
                .division(offerOpt.map(JobOffer::getDivision).orElse(null))
                .department(offerOpt.map(JobOffer::getDepartment).orElse(null))
                .category(offerOpt.map(JobOffer::getCategory).orElse(null))
                .build();

        jobDetailRepository.save(jobDetail);
        log.info("EmpJobDetail created for draft: {}", draftEmpNo);

        // --- Create EmpBenefitDetail from JobOffer ---
        EmpBenefitDetail benefitDetail = EmpBenefitDetail.builder()
                .employee(draft)
                .isPf(offerOpt.map(o -> Boolean.TRUE.equals(o.getPf())).orElse(false))
                .isEsi(offerOpt.map(o -> Boolean.TRUE.equals(o.getEsi())).orElse(false))
                .volPfPct(offerOpt.map(JobOffer::getVoluntaryPfPercentage)
                        .orElse(java.math.BigDecimal.ZERO))
                .isTravel(offerOpt.map(o -> Boolean.TRUE.equals(o.getTravel())).orElse(false))
                .isFood(offerOpt.map(o -> Boolean.TRUE.equals(o.getFood())).orElse(false))
                .isResidence(offerOpt.map(o -> Boolean.TRUE.equals(o.getResidence())).orElse(false))
                .build();

        benefitDetailRepository.save(benefitDetail);
        log.info("EmpBenefitDetail created for draft: {}", draftEmpNo);
    }
}
