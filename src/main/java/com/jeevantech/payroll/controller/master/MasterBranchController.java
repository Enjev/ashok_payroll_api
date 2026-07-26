package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.dto.request.master.BranchRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.BranchResponse;
import com.jeevantech.payroll.service.master.MasterBranchService;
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
@RequestMapping("/api/v1/master/branch")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Branch Management", description = "APIs for managing branch master data")
public class MasterBranchController {

    private final MasterBranchService branchService;

    @PostMapping
    @PreAuthorize("hasAnyAuthority('MASTER:CREATE', 'MANAGE_MASTERS')")
    @Operation(summary = "Create branch", description = "Create a new branch")
    public ResponseEntity<ApiResponse<BranchResponse>> createBranch(
            @Valid @RequestBody BranchRequest request) {
        BranchResponse branch = branchService.createBranch(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Branch created successfully", branch));
    }

    @PutMapping("/{branchId}")
    @PreAuthorize("hasAnyAuthority('MASTER:UPDATE', 'MANAGE_MASTERS')")
    @Operation(summary = "Update branch", description = "Update an existing branch")
    public ResponseEntity<ApiResponse<BranchResponse>> updateBranch(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId,
            @Valid @RequestBody BranchRequest request) {
        BranchResponse branch = branchService.updateBranch(branchId, request);
        return ResponseEntity.ok(ApiResponse.success("Branch updated successfully", branch));
    }

    @GetMapping("/{branchId}")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get branch by ID", description = "Retrieve a branch by its ID")
    public ResponseEntity<ApiResponse<BranchResponse>> getBranchById(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId) {
        BranchResponse branch = branchService.getBranchById(branchId);
        return ResponseEntity.ok(ApiResponse.success(branch));
    }

    @GetMapping("/code/{branchCode}")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get branch by code", description = "Retrieve a branch by its code")
    public ResponseEntity<ApiResponse<BranchResponse>> getBranchByCode(
            @Parameter(description = "Branch Code") @PathVariable("branchCode") String branchCode) {
        BranchResponse branch = branchService.getBranchByCode(branchCode);
        return ResponseEntity.ok(ApiResponse.success(branch));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get all branches", description = "Retrieve all branches")
    public ResponseEntity<ApiResponse<List<BranchResponse>>> getAllBranches() {
        List<BranchResponse> branches = branchService.getAllBranches();
        return ResponseEntity.ok(ApiResponse.success(branches));
    }

    @GetMapping("/active-list")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get active branches", description = "Retrieve all active branches")
    public ResponseEntity<ApiResponse<List<BranchResponse>>> getActiveBranches() {
        List<BranchResponse> branches = branchService.getActiveBranches();
        return ResponseEntity.ok(ApiResponse.success(branches));
    }

    @GetMapping("/company/{companyId}")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get branches by company", description = "Retrieve all branches for a company")
    public ResponseEntity<ApiResponse<List<BranchResponse>>> getBranchesByCompany(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId) {
        List<BranchResponse> branches = branchService.getBranchesByCompany(companyId);
        return ResponseEntity.ok(ApiResponse.success(branches));
    }

    @GetMapping("/company/{companyId}/active-list")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get active branches by company", description = "Retrieve all active branches for a company")
    public ResponseEntity<ApiResponse<List<BranchResponse>>> getActiveBranchesByCompany(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId) {
        List<BranchResponse> branches = branchService.getActiveBranchesByCompany(companyId);
        return ResponseEntity.ok(ApiResponse.success(branches));
    }
    
    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Search Branches", description = "Search branches with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchBranches(
            @Parameter(description = "Search term for branch name, code, or company name") @RequestParam(value = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "branchName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        
        Page<BranchResponse> branches = branchService.searchBranches(searchTerm, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("content", branches.getContent());
        response.put("totalElements", branches.getTotalElements());
        response.put("totalPages", branches.getTotalPages());
        response.put("currentPage", branches.getNumber());
        response.put("pageSize", branches.getSize());
        
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PatchMapping("/{branchId}/status")
    @PreAuthorize("hasAnyAuthority('MASTER:UPDATE', 'MANAGE_MASTERS')")
    @Operation(summary = "Update branch status", description = "Activate or deactivate a branch")
    public ResponseEntity<ApiResponse<BranchResponse>> updateStatus(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId,
            @Parameter(description = "Active status") @RequestParam("isActive") Boolean isActive) {
        BranchResponse branch = branchService.updateStatus(branchId, isActive);
        return ResponseEntity.ok(ApiResponse.success("Branch status updated successfully", branch));
    }
}


