package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.master.RateMultiplierDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.master.RateMultiplierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/master/rate-multiplier")
@RequiredArgsConstructor
@Tag(name = "Rate Multiplier Master", description = "APIs for managing Rate Multipliers")
public class RateMultiplierController {

    private final RateMultiplierService service;

    @PostMapping
    @Operation(summary = "Create Rate Multiplier")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<RateMultiplierDTO>> create(@Valid @RequestBody RateMultiplierDTO request) {
        RateMultiplierDTO response = service.createRateMultiplier(request);
        return ResponseEntity.ok(ApiResponse.success("Rate multiplier created successfully", response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Rate Multiplier")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<RateMultiplierDTO>> update(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody RateMultiplierDTO request) {
        RateMultiplierDTO response = service.updateRateMultiplier(id, request);
        return ResponseEntity.ok(ApiResponse.success("Rate multiplier updated successfully", response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Rate Multiplier by ID")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<RateMultiplierDTO>> getById(@PathVariable(name = "id") Integer id) {
        RateMultiplierDTO response = service.getRateMultiplierById(id);
        return ResponseEntity.ok(ApiResponse.success("Rate multiplier fetched successfully", response));
    }

    @GetMapping("/search")
    @Operation(summary = "Search Rate Multipliers", description = "Search and filter rate multipliers with pagination")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> search(
            @Parameter(description = "Search term") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Salary Category ID") @RequestParam(name = "categoryId", required = false) Integer categoryId,
            @Parameter(description = "Entity") @RequestParam(name = "entity", required = false) String entity,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "salaryCategory") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        // Cap page size to prevent unbounded queries (M6)
        int cappedSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, cappedSize, sort);
        Page<RateMultiplierDTO> rateMultipliers = service.searchRateMultipliers(searchTerm, categoryId, entity, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", rateMultipliers.getContent());
        response.put("totalElements", rateMultipliers.getTotalElements());
        response.put("totalPages", rateMultipliers.getTotalPages());
        response.put("currentPage", rateMultipliers.getNumber());
        response.put("pageSize", rateMultipliers.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Rate Multiplier")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Integer id) {
        service.deleteRateMultiplier(id);
        return ResponseEntity.ok(ApiResponse.success("Rate multiplier deleted successfully", null));
    }
}
