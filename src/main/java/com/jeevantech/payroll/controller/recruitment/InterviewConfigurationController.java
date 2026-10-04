package com.jeevantech.payroll.controller.recruitment;

import com.jeevantech.payroll.dto.recruitment.InterviewConfigurationRequestDTO;
import com.jeevantech.payroll.dto.recruitment.InterviewConfigurationResponseDTO;
import com.jeevantech.payroll.service.recruitment.InterviewConfigurationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/mobile/interviews/config")
@RequiredArgsConstructor
public class InterviewConfigurationController {

    private final InterviewConfigurationService interviewService;

    @PostMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<InterviewConfigurationResponseDTO> createConfiguration(@Valid @RequestBody InterviewConfigurationRequestDTO request) {
        return new ResponseEntity<>(interviewService.createInterviewConfiguration(request), HttpStatus.CREATED);
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<List<InterviewConfigurationResponseDTO>> getAllConfigurations() {
        return ResponseEntity.ok(interviewService.getAllConfigurations());
    }

    @GetMapping("/job/{jobPostingId}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<List<InterviewConfigurationResponseDTO>> getConfigurationsByJob(@PathVariable Long jobPostingId) {
        return ResponseEntity.ok(interviewService.getConfigurationsByJobPosting(jobPostingId));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:EDIT', 'JOB_POSTING:CREATE', 'JOB_POSTING:UPDATE', 'APPLICATION:CREATE', 'APPLICATION:UPDATE', 'INTERVIEW:CREATE', 'INTERVIEW:UPDATE')")
    public ResponseEntity<InterviewConfigurationResponseDTO> updateConfiguration(
            @PathVariable Long id, 
            @Valid @RequestBody InterviewConfigurationRequestDTO request) {
        return ResponseEntity.ok(interviewService.updateInterviewConfiguration(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:DELETE', 'JOB_POSTING:DELETE', 'APPLICATION:DELETE', 'INTERVIEW:DELETE')")
    public ResponseEntity<Void> deleteConfiguration(@PathVariable Long id) {
        interviewService.deleteInterviewConfiguration(id);
        return ResponseEntity.noContent().build();
    }
}
