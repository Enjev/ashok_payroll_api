package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.dto.master.TravelDeductionDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.master.TravelDeductionService;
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
@RequestMapping("/api/v1/master/travel-deduction")
@RequiredArgsConstructor
@Tag(name = "Travel Deduction Master", description = "APIs for managing Travel Deduction Rules")
public class TravelDeductionController {

    private final TravelDeductionService service;

    @PostMapping
    @Operation(summary = "Create Travel Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<TravelDeductionDTO>> create(@Valid @RequestBody TravelDeductionDTO request) {
        TravelDeductionDTO response = service.createTravelDeduction(request);
        return ResponseEntity.ok(ApiResponse.success("Travel deduction created successfully", response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Travel Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<TravelDeductionDTO>> update(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody TravelDeductionDTO request) {
        TravelDeductionDTO response = service.updateTravelDeduction(id, request);
        return ResponseEntity.ok(ApiResponse.success("Travel deduction updated successfully", response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Travel Deduction by ID")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<TravelDeductionDTO>> getById(@PathVariable(name = "id") Integer id) {
        TravelDeductionDTO response = service.getTravelDeductionById(id);
        return ResponseEntity.ok(ApiResponse.success("Travel deduction fetched successfully", response));
    }

    @GetMapping("/search")
    @Operation(summary = "Search Travel Deductions", description = "Search and filter travel deductions with pagination")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> search(
            @Parameter(description = "Search term") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Category ID") @RequestParam(name = "categoryId", required = false) Integer categoryId,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "id") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        int cappedSize = Math.min(size, 200);
        Pageable pageable = PageRequest.of(page, cappedSize, sort);
        Page<TravelDeductionDTO> deductions = service.searchTravelDeductions(searchTerm, categoryId, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", deductions.getContent());
        response.put("totalElements", deductions.getTotalElements());
        response.put("totalPages", deductions.getTotalPages());
        response.put("currentPage", deductions.getNumber());
        response.put("pageSize", deductions.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Travel Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Integer id) {
        service.deleteTravelDeduction(id);
        return ResponseEntity.ok(ApiResponse.success("Travel deduction deleted successfully", null));
    }
}