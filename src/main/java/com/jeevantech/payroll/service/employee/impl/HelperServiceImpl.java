package com.jeevantech.payroll.service.employee.impl;

import com.jeevantech.payroll.dto.request.employee.HelperCertificateRequest;
import com.jeevantech.payroll.dto.response.employee.HelperCertificateResponse;
import com.jeevantech.payroll.dto.response.employee.HelperSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpContactDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.employee.HelperService;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.storage.FileValidationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HelperServiceImpl implements HelperService {

    private final EmpMasterRepository empMasterRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final EmpContactDetailRepository empContactDetailRepository;
    private final FileStorageService fileStorageService;
    private final FileValidationService fileValidationService;

    @Override
    @Transactional(readOnly = true)
    public List<HelperSummaryResponse> getUnder18Helpers(
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            Integer divisionId,
            Integer designationId,
            Integer salaryCategoryId,
            String certificateStatus,
            String gender,
            Integer accommodationId) {

        LocalDate today = LocalDate.now();
        LocalDate cutoffDob = today.minusYears(18);

        String searchPattern = StringUtils.hasText(searchTerm)
                ? "%" + searchTerm.trim().toLowerCase() + "%"
                : null;

        List<EmpMaster> minors = empMasterRepository.findMinors(
                cutoffDob,
                today,
                searchPattern,
                departmentId,
                branchId,
                divisionId,
                designationId,
                salaryCategoryId,
                gender,
                accommodationId
        );

        // H-10: Batch fetch contacts in a single query to eliminate N+1 queries
        List<String> minorEmpNos = minors.stream().map(EmpMaster::getEmpNo).toList();
        Map<String, EmpContactDetail> contactMap = new HashMap<>();
        if (!minorEmpNos.isEmpty()) {
            try {
                List<EmpContactDetail> contacts = empContactDetailRepository.findByEmployee_EmpNoIn(minorEmpNos);
                for (EmpContactDetail cd : contacts) {
                    if (cd.getEmployee() != null) {
                        String empNo = cd.getEmployee().getEmpNo();
                        EmpContactDetail existing = contactMap.get(empNo);
                        if (existing == null || (!Boolean.TRUE.equals(existing.getIsPrimary()) && Boolean.TRUE.equals(cd.getIsPrimary()))) {
                            contactMap.put(empNo, cd);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to batch fetch contact details for helpers: {}", e.getMessage());
            }
        }

        List<HelperSummaryResponse> responseList = minors.stream()
                .map(emp -> mapToSummaryResponse(emp, contactMap.get(emp.getEmpNo())))
                .collect(Collectors.toList());

        // Filter by certificate status if specified
        if (StringUtils.hasText(certificateStatus)) {
            String filterStatus = certificateStatus.trim();
            responseList = responseList.stream()
                    .filter(h -> filterStatus.equalsIgnoreCase(h.getCertificateStatus()))
                    .collect(Collectors.toList());
        }

        return responseList;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<HelperSummaryResponse> getUnder18HelpersPaged(
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            Integer divisionId,
            Integer designationId,
            Integer salaryCategoryId,
            String certificateStatus,
            String gender,
            Integer accommodationId,
            Pageable pageable) {

        List<HelperSummaryResponse> allHelpers = getUnder18Helpers(
                searchTerm, departmentId, branchId, divisionId, designationId, salaryCategoryId, certificateStatus, gender, accommodationId);

        int total = allHelpers.size();
        int start = (int) pageable.getOffset();
        int end = Math.min((start + pageable.getPageSize()), total);

        List<HelperSummaryResponse> pagedContent = (start <= total)
                ? allHelpers.subList(start, end)
                : Collections.emptyList();

        return new PageImpl<>(pagedContent, pageable, total);
    }

    @Override
    @Transactional(readOnly = true)
    public HelperSummaryResponse getHelperByEmpNo(String empNo) {
        EmpMaster emp = empMasterRepository.findByIdWithAllDetails(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException("Employee not found with empNo: " + empNo));

        EmpContactDetail contact = empContactDetailRepository
                .findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(empNo)
                .orElse(null);

        return mapToSummaryResponse(emp, contact);
    }

    @Override
    @Transactional
    public HelperCertificateResponse saveOrUpdateCertificate(String empNo, HelperCertificateRequest request) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException("Employee not found with empNo: " + empNo));

        EmpJobDetail jobDetail = empJobDetailRepository.findByEmployee_EmpNo(empNo)
                .orElseGet(() -> {
                    EmpJobDetail newJob = new EmpJobDetail();
                    newJob.setEmployee(emp);
                    return newJob;
                });

        // Automatically calculate expiry date if not provided: certificateDate + validityDays
        LocalDate expiryDate = request.getCertificateExpiryDate();
        if (expiryDate == null) {
            expiryDate = request.getCertificateDate().plusDays(request.getCertificateValidityDays());
        }

        // Automatically change status to Active or Inactive based on expiry date
        LocalDate today = LocalDate.now();
        String computedStatus = expiryDate.isBefore(today) ? "Inactive" : "Active";

        jobDetail.setCertificateNumber(request.getCertificateNumber().trim());
        if (StringUtils.hasText(request.getCertificateUploadUrl())) {
            jobDetail.setCertificateUploadUrl(request.getCertificateUploadUrl().trim());
        }
        jobDetail.setCertificateDate(request.getCertificateDate());
        jobDetail.setCertificateValidityDays(request.getCertificateValidityDays());
        jobDetail.setCertificateExpiryDate(expiryDate);
        jobDetail.setCertificateStatus(computedStatus);

        EmpJobDetail saved = empJobDetailRepository.save(jobDetail);
        log.info("Saved work certificate for employee {}: number={}, expiry={}, status={}",
                empNo, saved.getCertificateNumber(), saved.getCertificateExpiryDate(), saved.getCertificateStatus());

        String presignedUrl = fileStorageService.toPresignedUrl(saved.getCertificateUploadUrl());
        String renewalStatus = calculateRenewalStatus(saved.getCertificateExpiryDate());

        return HelperCertificateResponse.builder()
                .empNo(empNo)
                .certificateNumber(saved.getCertificateNumber())
                .certificateUploadUrl(presignedUrl)
                .certificateDate(saved.getCertificateDate())
                .certificateValidityDays(saved.getCertificateValidityDays())
                .certificateExpiryDate(saved.getCertificateExpiryDate())
                .certificateStatus(saved.getCertificateStatus())
                .certificateRenewalStatus(renewalStatus)
                .notes(request.getNotes())
                .build();
    }

    @Override
    public Map<String, String> uploadCertificateFile(MultipartFile file) {
        fileValidationService.validate(file, FileValidationService.Profile.DOCUMENT);

        String objectKey = fileStorageService.uploadFile(file, "certificates");
        String presignedUrl = fileStorageService.toPresignedUrl(objectKey);

        Map<String, String> result = new HashMap<>();
        result.put("key", objectKey);
        result.put("url", presignedUrl);
        result.put("fileName", file.getOriginalFilename());
        result.put("fileSize", String.valueOf(file.getSize()));

        log.info("Helper certificate uploaded successfully: key={}", objectKey);
        return result;
    }

    private HelperSummaryResponse mapToSummaryResponse(EmpMaster emp, EmpContactDetail contact) {
        LocalDate today = LocalDate.now();
        Integer age = null;
        if (emp.getDob() != null) {
            age = Period.between(emp.getDob(), today).getYears();
        }

        EmpJobDetail job = emp.getJobDetail();

        String deptName = null;
        Integer deptId = null;
        String divisionName = null;
        Integer divisionId = null;
        String branchName = null;
        Integer branchId = null;
        String desigName = null;
        Integer desigId = null;
        String salaryCatName = null;
        Integer salaryCatId = null;
        String accomName = null;
        Integer accomId = null;

        String certNumber = null;
        String certUploadUrl = null;
        LocalDate certDate = null;
        Integer certValidityDays = null;
        LocalDate certExpiryDate = null;
        String certStatus = "Not Uploaded";
        String certRenewalStatus = "Pending";

        if (job != null) {
            if (job.getDepartment() != null) {
                deptName = job.getDepartment().getLookupValue();
                deptId = job.getDepartment().getLookupId();
            }
            if (job.getDivision() != null) {
                divisionName = job.getDivision().getLookupValue();
                divisionId = job.getDivision().getLookupId();
            }
            if (job.getBranch() != null) {
                branchName = job.getBranch().getBranchName();
                branchId = job.getBranch().getBranchId();
            }
            if (job.getDesignation() != null) {
                desigName = job.getDesignation().getLookupValue();
                desigId = job.getDesignation().getLookupId();
            }
            if (job.getSalaryCategory() != null) {
                salaryCatName = job.getSalaryCategory().getCategoryName();
                salaryCatId = job.getSalaryCategory().getId();
            }
            if (job.getAccommodation() != null) {
                accomName = job.getAccommodation().getLookupValue();
                accomId = job.getAccommodation().getLookupId();
            }

            certNumber = job.getCertificateNumber();
            if (StringUtils.hasText(job.getCertificateUploadUrl())) {
                certUploadUrl = fileStorageService.toPresignedUrl(job.getCertificateUploadUrl());
            }
            certDate = job.getCertificateDate();
            certValidityDays = job.getCertificateValidityDays();
            certExpiryDate = job.getCertificateExpiryDate();

            if (certExpiryDate != null) {
                certStatus = certExpiryDate.isBefore(today) ? "Inactive" : "Active";
                certRenewalStatus = calculateRenewalStatus(certExpiryDate);
            }
        }

        String mobile = contact != null ? contact.getMobileNo() : null;
        String email = contact != null ? contact.getEmailId() : null;

        return HelperSummaryResponse.builder()
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .email(email)
                .mobileNo(mobile)
                .dob(emp.getDob())
                .age(age)
                .department(deptName != null ? deptName : "-")
                .departmentId(deptId)
                .division(divisionName != null ? divisionName : "-")
                .divisionId(divisionId)
                .accommodation(accomName != null ? accomName : "-")
                .accommodationId(accomId)
                .branchName(branchName != null ? branchName : "-")
                .branchId(branchId)
                .designation(desigName != null ? desigName : "-")
                .designationId(desigId)
                .salaryCategory(salaryCatName != null ? salaryCatName : "-")
                .salaryCategoryId(salaryCatId)
                .status(emp.getStatus())
                .certificateNumber(certNumber)
                .certificateUploadUrl(certUploadUrl)
                .certificateDate(certDate)
                .certificateValidityDays(certValidityDays)
                .certificateExpiryDate(certExpiryDate)
                .certificateStatus(certStatus)
                .certificateRenewalStatus(certRenewalStatus)
                .build();
    }

    private String calculateRenewalStatus(LocalDate expiryDate) {
        if (expiryDate == null) return "Pending";
        LocalDate today = LocalDate.now();
        long days = ChronoUnit.DAYS.between(today, expiryDate);

        if (days < 0) {
            return "Renewal Overdue";
        }
        if (days <= 30) {
            return "Renewal Due (" + days + "d)";
        }
        return "Up to date";
    }
}

