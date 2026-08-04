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
    @PreAuthorize("hasAuthority('RECRUITMENT:EDIT')")
    public ResponseEntity<InterviewConfigurationResponseDTO> createConfiguration(@Valid @RequestBody InterviewConfigurationRequestDTO request) {
        return new ResponseEntity<>(interviewService.createInterviewConfiguration(request), HttpStatus.CREATED);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('RECRUITMENT:VIEW')")
    public ResponseEntity<List<InterviewConfigurationResponseDTO>> getAllConfigurations() {
        return ResponseEntity.ok(interviewService.getAllConfigurations());
    }

    @GetMapping("/job/{jobPostingId}")
    @PreAuthorize("hasAuthority('RECRUITMENT:VIEW')")
    public ResponseEntity<List<InterviewConfigurationResponseDTO>> getConfigurationsByJob(@PathVariable Long jobPostingId) {
        return ResponseEntity.ok(interviewService.getConfigurationsByJobPosting(jobPostingId));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('RECRUITMENT:EDIT')")
    public ResponseEntity<InterviewConfigurationResponseDTO> updateConfiguration(
            @PathVariable Long id, 
            @Valid @RequestBody InterviewConfigurationRequestDTO request) {
        return ResponseEntity.ok(interviewService.updateInterviewConfiguration(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('RECRUITMENT:DELETE')")
    public ResponseEntity<Void> deleteConfiguration(@PathVariable Long id) {
        interviewService.deleteInterviewConfiguration(id);
        return ResponseEntity.noContent().build();
    }
}
