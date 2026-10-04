package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.CompanyRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.CompanyResponse;
import com.jeevantech.payroll.service.master.MasterCompanyService;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/master/company")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Company Management", description = "APIs for managing company master data")
public class MasterCompanyController {

    private final MasterCompanyService companyService;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create company", description = "Create a new company")
    public ResponseEntity<ApiResponse<CompanyResponse>> createCompany(
            @Valid @RequestBody CompanyRequest request) {
        CompanyResponse company = companyService.createCompany(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Company created successfully", company));
    }

    @PutMapping("/{companyId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update company", description = "Update an existing company")
    public ResponseEntity<ApiResponse<CompanyResponse>> updateCompany(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId,
            @Valid @RequestBody CompanyRequest request) {
        CompanyResponse company = companyService.updateCompany(companyId, request);
        return ResponseEntity.ok(ApiResponse.success("Company updated successfully", company));
    }

    @GetMapping("/{companyId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get company by ID", description = "Retrieve a company by its ID")
    public ResponseEntity<ApiResponse<CompanyResponse>> getCompanyById(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId) {
        CompanyResponse company = companyService.getCompanyById(companyId);
        return ResponseEntity.ok(ApiResponse.success(company));
    }

    @GetMapping("/code/{companyCode}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get company by code", description = "Retrieve a company by its code")
    public ResponseEntity<ApiResponse<CompanyResponse>> getCompanyByCode(
            @Parameter(description = "Company Code") @PathVariable("companyCode") String companyCode) {
        CompanyResponse company = companyService.getCompanyByCode(companyCode);
        return ResponseEntity.ok(ApiResponse.success(company));
    }

    // Dropdown/reference source: any authenticated user (the company control
    // page uses /search + byId below, which stay gated by PAYROLL_SETTINGS).
    @GetMapping
    @Operation(summary = "Get all companies", description = "Retrieve all companies")
    public ResponseEntity<ApiResponse<List<CompanyResponse>>> getAllCompanies() {
        List<CompanyResponse> companies = companyService.getAllCompanies();
        return ResponseEntity.ok(ApiResponse.success(companies));
    }

    @GetMapping({"/active-list", "/active"})
    @Operation(summary = "Get active companies", description = "Retrieve all active companies")
    public ResponseEntity<ApiResponse<List<CompanyResponse>>> getActiveCompanies() {
        List<CompanyResponse> companies = companyService.getActiveCompanies();
        return ResponseEntity.ok(ApiResponse.success(companies));
    }
    
    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Companies", description = "Search companies with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchCompanies(
            @Parameter(description = "Search term for company name or code") @RequestParam(value = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Active status filter") @RequestParam(value = "isActive", required = false) Boolean isActive,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "companyName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        
        Page<CompanyResponse> companies = companyService.searchCompanies(searchTerm, isActive, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("content", companies.getContent());
        response.put("totalElements", companies.getTotalElements());
        response.put("totalPages", companies.getTotalPages());
        response.put("currentPage", companies.getNumber());
        response.put("pageSize", companies.getSize());
        
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PatchMapping("/{companyId}/status")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update company status", description = "Activate or deactivate a company")
    public ResponseEntity<ApiResponse<CompanyResponse>> updateStatus(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId,
            @Parameter(description = "Active status") @RequestParam("isActive") Boolean isActive) {
        CompanyResponse company = companyService.updateStatus(companyId, isActive);
        return ResponseEntity.ok(ApiResponse.success("Company status updated successfully", company));
    }
}


