package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.master.FoodDeductionDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.master.FoodDeductionService;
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
@RequestMapping("/api/v1/master/food-deduction")
@RequiredArgsConstructor
@Tag(name = "Food Deduction Master", description = "APIs for managing Food Deduction Rules")
public class FoodDeductionController {

    private final FoodDeductionService service;

    @PostMapping
    @Operation(summary = "Create Food Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<FoodDeductionDTO>> create(@Valid @RequestBody FoodDeductionDTO request) {
        FoodDeductionDTO response = service.createFoodDeduction(request);
        return ResponseEntity.ok(ApiResponse.success("Food deduction created successfully", response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Food Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<FoodDeductionDTO>> update(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody FoodDeductionDTO request) {
        FoodDeductionDTO response = service.updateFoodDeduction(id, request);
        return ResponseEntity.ok(ApiResponse.success("Food deduction updated successfully", response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Food Deduction by ID")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<FoodDeductionDTO>> getById(@PathVariable(name = "id") Integer id) {
        FoodDeductionDTO response = service.getFoodDeductionById(id);
        return ResponseEntity.ok(ApiResponse.success("Food deduction fetched successfully", response));
    }

    @GetMapping("/search")
    @Operation(summary = "Search Food Deductions", description = "Search and filter food deductions with pagination")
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

        // Cap page size to prevent unbounded queries (M6)
        int cappedSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, cappedSize, sort);
        Page<FoodDeductionDTO> deductions = service.searchFoodDeductions(searchTerm, categoryId, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", deductions.getContent());
        response.put("totalElements", deductions.getTotalElements());
        response.put("totalPages", deductions.getTotalPages());
        response.put("currentPage", deductions.getNumber());
        response.put("pageSize", deductions.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Food Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Integer id) {
        service.deleteFoodDeduction(id);
        return ResponseEntity.ok(ApiResponse.success("Food deduction deleted successfully", null));
    }
}
