package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.system.JobHealthResponseDTO;
import com.jeevantech.payroll.dto.system.JobRunRequestDTO;
import com.jeevantech.payroll.dto.system.JobRunResponseDTO;
import com.jeevantech.payroll.service.system.JobExecutionService;
import com.jeevantech.payroll.service.system.JobRunService;
import com.jeevantech.payroll.service.system.RateLimitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/api/v1/system/jobs")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Cron Jobs Management", description = "Endpoints for cron scheduling, manual job runs, health metrics, and execution history")
public class CronJobController {

    private final JobRunService jobRunService;
    private final JobExecutionService jobExecutionService;
    private final RateLimitService rateLimitService;

    @GetMapping("/health")
    @PreAuthorize("hasAnyAuthority('WEBSITE_SETTINGS:VIEW_ALL', 'ATTENDANCE:ADMIN', 'SUPER_ADMIN')")
    @Operation(summary = "Get cron jobs health and overview statistics")
    public ResponseEntity<ApiResponse<JobHealthResponseDTO>> getJobHealth() {
        JobHealthResponseDTO health = jobRunService.getSystemJobHealth();
        return ResponseEntity.ok(ApiResponse.success(health));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyAuthority('WEBSITE_SETTINGS:VIEW_ALL', 'ATTENDANCE:ADMIN', 'SUPER_ADMIN')")
    @Operation(summary = "Get paginated job runs execution history")
    public ResponseEntity<ApiResponse<Page<JobRunResponseDTO>>> getJobHistory(
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String triggerType,
            @RequestParam(required = false) String period,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "startedAt"));
        Page<JobRunResponseDTO> history = jobRunService.getFilteredJobs(jobType, status, triggerType, period, pageable);
        return ResponseEntity.ok(ApiResponse.success(history));
    }

    @GetMapping("/summary-by-date")
    @PreAuthorize("hasAnyAuthority('WEBSITE_SETTINGS:VIEW_ALL', 'ATTENDANCE:ADMIN', 'SUPER_ADMIN')")
    @Operation(summary = "Get the latest job run for a specific date or period")
    public ResponseEntity<ApiResponse<JobRunResponseDTO>> getSummaryByDate(
            @RequestParam String date,
            @RequestParam(required = false) String jobType
    ) {
        Optional<JobRunResponseDTO> run = jobRunService.getLatestRunByPeriod(jobType, date);
        return ResponseEntity.ok(ApiResponse.success(run.orElse(null)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('WEBSITE_SETTINGS:VIEW_ALL', 'ATTENDANCE:ADMIN', 'SUPER_ADMIN')")
    @Operation(summary = "Get job run details by ID")
    public ResponseEntity<ApiResponse<JobRunResponseDTO>> getJobById(@PathVariable Long id) {
        return jobRunService.getJobRunById(id)
                .map(run -> ResponseEntity.ok(ApiResponse.success(run)))
                .orElseGet(() -> ResponseEntity.status(404).body(ApiResponse.error("Job run not found")));
    }

    @PostMapping("/run")
    @PreAuthorize("hasAnyAuthority('WEBSITE_SETTINGS:UPDATE', 'ATTENDANCE:ADMIN', 'SUPER_ADMIN')")
    @Operation(summary = "Trigger a cron / batch job execution")
    public ResponseEntity<ApiResponse<JobRunResponseDTO>> runJob(
            @Valid @RequestBody JobRunRequestDTO request,
            Principal principal
    ) {
        String username = (principal != null) ? principal.getName() : "SUPER_ADMIN";
        rateLimitService.checkBatchTriggerRateLimit(username);

        log.info("User {} manually triggering job: {}", username, request.getJobType());
        JobRunResponseDTO triggered = jobExecutionService.triggerJob(request, username);

        return ResponseEntity.accepted().body(ApiResponse.success("Job execution initiated successfully", triggered));
    }
}
