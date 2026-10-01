package com.jeevantech.payroll.controller.recruitment;

import com.jeevantech.payroll.dto.recruitment.JobPostingRequestDTO;
import com.jeevantech.payroll.dto.recruitment.JobPostingResponseDTO;
import com.jeevantech.payroll.service.recruitment.JobPostingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/mobile/jobs")
@RequiredArgsConstructor
public class MobileJobController {

    private final JobPostingService jobPostingService;

    // Public/Candidate view
    @GetMapping
    public ResponseEntity<List<JobPostingResponseDTO>> getActiveJobs() {
        return ResponseEntity.ok(jobPostingService.getActiveJobPostings());
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobPostingResponseDTO> getJobById(@PathVariable Long id) {
        return ResponseEntity.ok(jobPostingService.getJobPostingById(id));
    }

    // Admin view
    @GetMapping("/all")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<List<JobPostingResponseDTO>> getAllJobs() {
        return ResponseEntity.ok(jobPostingService.getAllJobPostings());
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<JobPostingResponseDTO> createJob(@Valid @RequestBody JobPostingRequestDTO request) {
        JobPostingResponseDTO created = jobPostingService.createJobPosting(request);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<JobPostingResponseDTO> updateJob(
            @PathVariable Long id, 
            @Valid @RequestBody JobPostingRequestDTO request) {
        return ResponseEntity.ok(jobPostingService.updateJobPosting(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:DELETE', 'JOB_POSTING:DELETE', 'APPLICATION:DELETE', 'INTERVIEW:DELETE')")
    public ResponseEntity<Void> deleteJob(@PathVariable Long id) {
        jobPostingService.deleteJobPosting(id);
        return ResponseEntity.noContent().build();
    }
}
