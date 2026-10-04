package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.JobDetailRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.master.JobDetailResponse;
import com.jeevantech.payroll.service.master.MasterJobDetailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/master/job-detail")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Job Detail", description = "Master Job Detail management APIs")
public class MasterJobDetailController {

    private final MasterJobDetailService service;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create Job Detail")
    public ResponseEntity<ApiResponse<JobDetailResponse>> createJobDetail(@Valid @RequestBody JobDetailRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Job Detail created successfully", service.createJobDetail(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update Job Detail")
    public ResponseEntity<ApiResponse<JobDetailResponse>> updateJobDetail(@PathVariable Integer id, @Valid @RequestBody JobDetailRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Job Detail updated successfully", service.updateJobDetail(id, request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Job Detail by ID")
    public ResponseEntity<ApiResponse<JobDetailResponse>> getJobDetailById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponse.success(service.getJobDetailById(id)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete Job Detail")
    public ResponseEntity<ApiResponse<Void>> deleteJobDetail(@PathVariable Integer id) {
        service.deleteJobDetail(id);
        return ResponseEntity.ok(ApiResponse.success("Job Detail deleted successfully", null));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Job Details")
    public ResponseEntity<ApiResponse<PagedResponse<JobDetailResponse>>> searchJobDetails(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "jobDetailName") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        Page<JobDetailResponse> results = service.searchJobDetails(search, pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    // Dropdown/reference source: any authenticated user.
    @GetMapping("/active")
    @Operation(summary = "Get all active Job Details")
    public ResponseEntity<ApiResponse<List<JobDetailResponse>>> getActiveJobDetails() {
        return ResponseEntity.ok(ApiResponse.success(service.getActiveJobDetails()));
    }
}
