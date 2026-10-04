package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.BenefitsNormsRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.BenefitsNormsResponse;
import com.jeevantech.payroll.service.master.BenefitsNormsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * REST Controller for Benefits Norms Management
 * 
 * Endpoints:
 * - POST /api/v1/benefits-norms: Create/Update
 * - GET /api/v1/benefits-norms/active: Get current active
 * - GET /api/v1/benefits-norms/history: Get all versions
 * - GET /api/v1/benefits-norms/{id}: Get by ID
 * - GET /api/v1/benefits-norms/by-name/{name}: Get by name
 * - DELETE /api/v1/benefits-norms/{id}: Deactivate
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/benefits-norms")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Benefits Norms Management", description = "PF & ESI Benefits Norms Master Data APIs")
public class BenefitsNormsController {

    private final BenefitsNormsService benefitsNormsService;

    /**
     * Create or Update Benefits Norms
     * If ID is provided in request, updates existing record
     * Otherwise creates new record
     */
    @PostMapping
    @PreAuthorize("hasAuthority(#request.id == null ? 'PAYROLL_SETTINGS:CREATE' : 'PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Create or Update Benefits Norms",
            description = "Create new benefits norms or update existing one. Provide ID to update.")
    public ResponseEntity<ApiResponse<BenefitsNormsResponse>> createOrUpdateBenefitsNorms(
            @Valid @RequestBody BenefitsNormsRequest request) {

        log.info("Request to create/update benefits norms: {}", request.getBenefitName());

        BenefitsNormsResponse response = benefitsNormsService.createOrUpdateBenefitsNorms(request);

        String message = request.getId() != null ? "Benefits norms updated successfully" 
                                                   : "Benefits norms created successfully";

        return ResponseEntity.status(HttpStatus.OK)
                .body(ApiResponse.success(message, response));
    }

    /**
     * Get Currently Active Benefits Norms
     * Returns the most recent active record
     */
    @GetMapping("/active")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Current Active Benefits Norms",
            description = "Retrieve the currently active benefits norms (most recent effective date)")
    public ResponseEntity<ApiResponse<List<BenefitsNormsResponse>>> getCurrentActiveBenefitsNorms() {

        log.info("Request to get current active benefits norms");

        List<BenefitsNormsResponse> response = benefitsNormsService.getCurrentActiveBenefitsNorms();

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Get All Active Benefits Norms History
     */
    @GetMapping("/history")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Benefits Norms History",
            description = "Retrieve all active benefits norms records ordered by effective date")
    public ResponseEntity<ApiResponse<List<BenefitsNormsResponse>>> getAllActiveBenefitsNorms() {

        log.info("Request to get benefits norms history");

        List<BenefitsNormsResponse> response = benefitsNormsService.getAllActiveBenefitsNorms();

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Get Benefits Norms by ID
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Benefits Norms by ID",
            description = "Retrieve a specific benefits norms record by ID")
    public ResponseEntity<ApiResponse<BenefitsNormsResponse>> getBenefitsNormsById(
            @Parameter(description = "Benefits Norms ID") @PathVariable Long id) {

        log.info("Request to get benefits norms with ID: {}", id);

        BenefitsNormsResponse response = benefitsNormsService.getBenefitsNormsById(id);

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Get Benefits Norms by Benefit Name
     */
    @GetMapping("/by-name/{name}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Benefits Norms by Name",
            description = "Retrieve benefits norms by benefit name (e.g., PF, ESI)")
    public ResponseEntity<ApiResponse<BenefitsNormsResponse>> getBenefitsNormsByName(
            @Parameter(description = "Benefit Name") @PathVariable String name) {

        log.info("Request to get benefits norms with name: {}", name);

        BenefitsNormsResponse response = benefitsNormsService.getBenefitsNormsByName(name);

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Get Benefits Norms Effective on Specific Date
     */
    @GetMapping("/by-date/{date}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Benefits Norms by Date",
            description = "Retrieve benefits norms effective on or before a specific date")
    public ResponseEntity<ApiResponse<BenefitsNormsResponse>> getBenefitsNormsByDate(
            @Parameter(description = "Date in yyyy-MM-dd format") 
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        log.info("Request to get benefits norms for date: {}", date);

        BenefitsNormsResponse response = benefitsNormsService.getBenefitsNormsByDate(date);

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Search Benefits Norms with Pagination
     */
    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Benefits Norms",
            description = "Search benefits norms with pagination and sorting")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchBenefitsNorms(
            @Parameter(description = "Search term for benefit name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "benefitName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        log.info("Request to search benefits norms with term: {}", searchTerm);

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<BenefitsNormsResponse> pageResponse = benefitsNormsService.searchBenefitsNorms(searchTerm, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", pageResponse.getContent());
        response.put("totalElements", pageResponse.getTotalElements());
        response.put("totalPages", pageResponse.getTotalPages());
        response.put("currentPage", pageResponse.getNumber());
        response.put("pageSize", pageResponse.getSize());
        response.put("hasNext", pageResponse.hasNext());
        response.put("hasPrevious", pageResponse.hasPrevious());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Get All Benefits Norms with Pagination
     */
    @GetMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get All Benefits Norms",
            description = "Retrieve all benefits norms records with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllBenefitsNorms(
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "effectiveFrom") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "desc") String sortDir) {

        log.info("Request to get all benefits norms with pagination");

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<BenefitsNormsResponse> pageResponse = benefitsNormsService.getAllBenefitsNorms(pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", pageResponse.getContent());
        response.put("totalElements", pageResponse.getTotalElements());
        response.put("totalPages", pageResponse.getTotalPages());
        response.put("currentPage", pageResponse.getNumber());
        response.put("pageSize", pageResponse.getSize());
        response.put("hasNext", pageResponse.hasNext());
        response.put("hasPrevious", pageResponse.hasPrevious());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /**
     * Deactivate Benefits Norms (Soft Delete)
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Deactivate Benefits Norms",
            description = "Deactivate benefits norms record (soft delete)")
    public ResponseEntity<ApiResponse<String>> deactivateBenefitsNorms(
            @Parameter(description = "Benefits Norms ID") @PathVariable Long id) {

        log.info("Request to deactivate benefits norms with ID: {}", id);

        benefitsNormsService.deactivateBenefitsNorms(id);

        return ResponseEntity.ok(ApiResponse.success("Benefits norms deactivated successfully"));
    }
}
