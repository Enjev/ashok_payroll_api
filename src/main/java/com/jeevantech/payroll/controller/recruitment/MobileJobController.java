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
    @PreAuthorize("hasAuthority('RECRUITMENT:VIEW')")
    public ResponseEntity<List<JobPostingResponseDTO>> getAllJobs() {
        return ResponseEntity.ok(jobPostingService.getAllJobPostings());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('RECRUITMENT:EDIT')")
    public ResponseEntity<JobPostingResponseDTO> createJob(@Valid @RequestBody JobPostingRequestDTO request) {
        JobPostingResponseDTO created = jobPostingService.createJobPosting(request);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('RECRUITMENT:EDIT')")
    public ResponseEntity<JobPostingResponseDTO> updateJob(
            @PathVariable Long id, 
            @Valid @RequestBody JobPostingRequestDTO request) {
        return ResponseEntity.ok(jobPostingService.updateJobPosting(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('RECRUITMENT:DELETE')")
    public ResponseEntity<Void> deleteJob(@PathVariable Long id) {
        jobPostingService.deleteJobPosting(id);
        return ResponseEntity.noContent().build();
    }
}
