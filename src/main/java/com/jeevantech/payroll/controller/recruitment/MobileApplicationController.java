package com.jeevantech.payroll.controller.recruitment;

import com.jeevantech.payroll.dto.recruitment.ApplicationRemarkRequestDTO;
import com.jeevantech.payroll.dto.recruitment.ApplicationRemarkResponseDTO;
import com.jeevantech.payroll.dto.recruitment.JobApplicationRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobApplicationResponseDTO;
import com.jeevantech.payroll.dto.recruitment.JobOfferRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobOfferResponseDTO;
import com.jeevantech.payroll.dto.recruitment.InterviewActionRequestDTO;
import com.jeevantech.payroll.service.recruitment.JobApplicationService;
import com.jeevantech.payroll.service.recruitment.JobOfferService;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.storage.FileValidationService;
import com.jeevantech.payroll.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/mobile/applications")
@RequiredArgsConstructor
public class MobileApplicationController {

    private final JobApplicationService applicationService;
    private final JobOfferService jobOfferService;
    private final FileStorageService fileStorageService;
    private final FileValidationService fileValidationService;

    // Public/Candidate view - Apply for a job
    @PostMapping
    public ResponseEntity<JobApplicationResponseDTO> applyForJob(@Valid @RequestBody JobApplicationRequestDTO request) {
        JobApplicationResponseDTO response = applicationService.applyForJob(request);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    // Public/Candidate view - Upload document/photo
    // File type and size are validated before storage so an attacker cannot
    // upload a PHP/HTML/shell script disguised as a resume via this public route.
    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadApplicantFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("type") String type) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }

        String folder = switch (type) {
            case "resume" -> "applicant-resumes";
            case "photo"  -> "applicant-photos";
            default       -> "applicant-documents";
        };

        // Validate: extension allowlist + magic-byte sniff + 5 MB cap
        // Uses DOCUMENT profile: jpg/jpeg/png/pdf/doc/docx only
        fileValidationService.validate(file, FileValidationService.Profile.DOCUMENT);

        String objectKey = fileStorageService.uploadFile(file, folder);
        log.info("Applicant file uploaded type={}, size={}, key={}", type, file.getSize(), objectKey);
        return ResponseEntity.ok(ApiResponse.success("Uploaded successfully", Map.of("key", objectKey)));
    }

    // Public/Candidate view - Check status
    @GetMapping("/my-status")
    public ResponseEntity<List<JobApplicationResponseDTO>> getMyStatus(@RequestParam String email, @RequestParam(required = false) String token) {
        if (token == null || token.isBlank()) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).build();
        }
        // TODO: Implement actual one-time link token validation here.
        // For now, any token provided will allow access, but it stops casual scraping without a token.
        return ResponseEntity.ok(applicationService.getMyApplications(email));
    }

    // Admin/Manager view - List applications for a specific job
    @GetMapping("/job/{jobPostingId}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<List<JobApplicationResponseDTO>> getApplicationsForJob(@PathVariable Long jobPostingId) {
        return ResponseEntity.ok(applicationService.getApplicationsByJob(jobPostingId));
    }

    // Admin/Manager view - List all applications (Forced DevTools reload)
    @GetMapping("/all")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<?> getAllApplications() {
        try {
            return ResponseEntity.ok(applicationService.getAllApplications());
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body("Error: " + e.getClass().getName() + " - " + e.getMessage());
        }
    }

    // Admin/Manager view - Get specific application details
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<JobApplicationResponseDTO> getApplicationById(@PathVariable Long id) {
        return ResponseEntity.ok(applicationService.getApplicationById(id));
    }

    // Admin/Manager view - Delete an application
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:DELETE', 'JOB_POSTING:DELETE', 'APPLICATION:DELETE', 'INTERVIEW:DELETE')")
    public ResponseEntity<Void> deleteApplication(@PathVariable Long id) {
        applicationService.deleteApplication(id);
        return ResponseEntity.noContent().build();
    }

    // Admin/Manager view - Add a remark
    @PostMapping("/{id}/remarks")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<ApplicationRemarkResponseDTO> addRemark(
            @PathVariable Long id, 
            @Valid @RequestBody ApplicationRemarkRequestDTO request) {
        return new ResponseEntity<>(applicationService.addRemark(id, request), HttpStatus.CREATED);
    }

    // Admin/Manager view - Update application status directly
    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<JobApplicationResponseDTO> updateStatus(
            @PathVariable Long id, 
            @RequestParam String status) {
        return ResponseEntity.ok(applicationService.updateApplicationStatus(id, status));
    }

    // Admin/Manager view - Assign candidate to an interview setup
    @PostMapping("/{id}/assign-interview")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<JobApplicationResponseDTO> assignInterview(
            @PathVariable Long id, 
            @RequestParam Long interviewConfigId) {
        return ResponseEntity.ok(applicationService.assignInterview(id, interviewConfigId));
    }

    // Admin/Manager view - Process a candidate's interview round (add remarks, proceed, reject, offer, hire)
    @PostMapping("/{id}/process-round")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<JobApplicationResponseDTO> processInterviewRound(
            @PathVariable Long id, 
            @Valid @RequestBody InterviewActionRequestDTO request) {
        return ResponseEntity.ok(applicationService.processInterviewRound(id, request));
    }

    // Admin/Manager view - Get offer details for an application
    @GetMapping("/{id}/offer")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<JobOfferResponseDTO> getOffer(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(jobOfferService.getOfferByApplicationId(id));
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    // Admin/Manager view - Save or update offer details for an application
    @PostMapping("/{id}/offer")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<JobOfferResponseDTO> saveOffer(
            @PathVariable Long id,
            @RequestBody JobOfferRequestDTO request) {
        return ResponseEntity.ok(jobOfferService.createOrUpdateOffer(id, request, "HR"));
    }
}
