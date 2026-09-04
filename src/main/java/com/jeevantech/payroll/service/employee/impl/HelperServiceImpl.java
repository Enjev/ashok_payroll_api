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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    @Override
    @Transactional(readOnly = true)
    public List<HelperSummaryResponse> getUnder18Helpers(
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            String certificateStatus) {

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
                branchId
        );

        List<HelperSummaryResponse> responseList = minors.stream()
                .map(this::mapToSummaryResponse)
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
    public HelperSummaryResponse getHelperByEmpNo(String empNo) {
        EmpMaster emp = empMasterRepository.findByIdWithAllDetails(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException("Employee not found with empNo: " + empNo));

        return mapToSummaryResponse(emp);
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
        if (file.isEmpty()) {
            throw new IllegalArgumentException("File cannot be empty");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || !originalFilename.contains(".")) {
            throw new IllegalArgumentException("Invalid file name.");
        }
        
        String extension = originalFilename.substring(originalFilename.lastIndexOf(".")).toLowerCase();
        if (!List.of(".jpg", ".jpeg", ".png", ".pdf").contains(extension)) {
            throw new IllegalArgumentException("Invalid file extension. Only JPEG, PNG, and PDF are allowed.");
        }

        // Validate magic bytes to prevent spoofing
        try (java.io.InputStream is = file.getInputStream()) {
            byte[] header = new byte[4];
            if (is.read(header) < 4) {
                throw new IllegalArgumentException("File is too small to be valid.");
            }
            
            boolean isJpeg = header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF;
            boolean isPng = header[0] == (byte) 0x89 && header[1] == (byte) 0x50 && header[2] == (byte) 0x4E && header[3] == (byte) 0x47;
            boolean isPdf = header[0] == (byte) 0x25 && header[1] == (byte) 0x50 && header[2] == (byte) 0x44 && header[3] == (byte) 0x46; // "%PDF"

            if (!isJpeg && !isPng && !isPdf) {
                throw new IllegalArgumentException("Invalid file content. Real format does not match allowed types.");
            }
        } catch (java.io.IOException e) {
            log.error("Failed to read file for validation", e);
            throw new RuntimeException("Could not validate file format", e);
        }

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

    private HelperSummaryResponse mapToSummaryResponse(EmpMaster emp) {
        LocalDate today = LocalDate.now();
        Integer age = null;
        if (emp.getDob() != null) {
            age = Period.between(emp.getDob(), today).getYears();
        }

        EmpJobDetail job = emp.getJobDetail();

        String deptName = null;
        Integer deptId = null;
        String branchName = null;
        Integer branchId = null;
        String desigName = null;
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
            if (job.getBranch() != null) {
                branchName = job.getBranch().getBranchName();
                branchId = job.getBranch().getBranchId();
            }
            if (job.getDesignation() != null) {
                desigName = job.getDesignation().getLookupValue();
            }
            if (job.getAccommodation() != null) {
                accomName = job.getAccommodation().getLookupValue();
                accomId = job.getAccommodation().getLookupId();
            }

            certNumber = job.getCertificateNumber();
            certUploadUrl = fileStorageService.toPresignedUrl(job.getCertificateUploadUrl());
            certDate = job.getCertificateDate();
            certValidityDays = job.getCertificateValidityDays();
            certExpiryDate = job.getCertificateExpiryDate();

            if (certExpiryDate != null) {
                certStatus = certExpiryDate.isBefore(today) ? "Inactive" : "Active";
                certRenewalStatus = calculateRenewalStatus(certExpiryDate);
            }
        }

        // Fetch primary mobile/email if available
        String mobile = null;
        String email = null;
        try {
            Optional<EmpContactDetail> contactOpt = empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(emp.getEmpNo());
            if (contactOpt.isPresent()) {
                mobile = contactOpt.get().getMobileNo();
                email = contactOpt.get().getEmailId();
            }
        } catch (Exception ignored) {}

        return HelperSummaryResponse.builder()
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .email(email)
                .mobileNo(mobile)
                .dob(emp.getDob())
                .age(age)
                .department(deptName != null ? deptName : "-")
                .departmentId(deptId)
                .accommodation(accomName != null ? accomName : "Company Hostel")
                .accommodationId(accomId)
                .branchName(branchName != null ? branchName : "-")
                .branchId(branchId)
                .designation(desigName != null ? desigName : "-")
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
