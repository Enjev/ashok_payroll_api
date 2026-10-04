package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.master.bonus.BonusMasterRequest;
import com.jeevantech.payroll.dto.master.bonus.BonusMasterResponse;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.service.master.BonusMasterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/master/bonus")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Bonus Master", description = "APIs for managing Bonus Master rules")
public class BonusMasterController {

    private final BonusMasterService bonusMasterService;

    @PostMapping
    @Operation(summary = "Create Bonus Master")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<BonusMasterResponse>> create(@Valid @RequestBody BonusMasterRequest request) {
        BonusMasterResponse response = bonusMasterService.createBonusMaster(request);
        return ResponseEntity.ok(ApiResponse.success("Bonus Master created successfully", response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Bonus Master")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<BonusMasterResponse>> update(
            @PathVariable(name = "id") Long id,
            @Valid @RequestBody BonusMasterRequest request) {
        BonusMasterResponse response = bonusMasterService.updateBonusMaster(id, request);
        return ResponseEntity.ok(ApiResponse.success("Bonus Master updated successfully", response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Bonus Master by ID")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<BonusMasterResponse>> getById(@PathVariable(name = "id") Long id) {
        BonusMasterResponse response = bonusMasterService.getBonusMasterById(id);
        return ResponseEntity.ok(ApiResponse.success("Bonus Master fetched successfully", response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Bonus Master")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Long id) {
        bonusMasterService.deleteBonusMaster(id);
        return ResponseEntity.ok(ApiResponse.success("Bonus Master deleted successfully", null));
    }

    @GetMapping
    @Operation(summary = "Get Paged Bonus Masters with search and filters")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PagedResponse<BonusMasterResponse>>> getAll(
            @Parameter(description = "Search term") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Branch ID") @RequestParam(name = "branchId", required = false) Integer branchId,
            @Parameter(description = "Salary Category ID") @RequestParam(name = "salaryCategoryId", required = false) Integer salaryCategoryId,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "10") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "id") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        Pageable pageable = PageRequest.of(Math.max(0, page), PaginationConfig.capSize(size > 0 ? size : 10), sort);

        PagedResponse<BonusMasterResponse> response = bonusMasterService.getPagedBonusMasters(searchTerm, branchId, salaryCategoryId, pageable);
        return ResponseEntity.ok(ApiResponse.success("Bonus Masters fetched successfully", response));
    }
}