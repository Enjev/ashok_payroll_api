package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.MasterSalaryCategoryRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.MasterSalaryCategoryResponse;
import com.jeevantech.payroll.service.master.MasterSalaryCategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1/master/salary-category")
@RequiredArgsConstructor
@Tag(name = "Salary Category Master", description = "APIs for managing Salary Categories and their Structures")
public class MasterSalaryCategoryController {

    private final MasterSalaryCategoryService categoryService;

    @PostMapping
    @Operation(summary = "Create Salary Category")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<MasterSalaryCategoryResponse>> create(
            @Valid @RequestBody MasterSalaryCategoryRequest request) {
        MasterSalaryCategoryResponse response = categoryService.createCategory(request);
        return ResponseEntity.ok(ApiResponse.success("Salary category created successfully", response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Salary Category")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<MasterSalaryCategoryResponse>> update(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody MasterSalaryCategoryRequest request) {
        MasterSalaryCategoryResponse response = categoryService.updateCategory(id, request);
        return ResponseEntity.ok(ApiResponse.success("Salary category updated successfully", response));
    }

    // Dropdown/reference source: any authenticated user (the salary-category
    // control page uses /search + byId below, which stay gated).
    @GetMapping
    @Operation(summary = "Get all Salary Categories")
    public ResponseEntity<ApiResponse<List<MasterSalaryCategoryResponse>>> getAll() {
        List<MasterSalaryCategoryResponse> response = categoryService.getAllCategories();
        return ResponseEntity.ok(ApiResponse.success("Salary categories fetched successfully", response));
    }
    
    @GetMapping("/search")
    @Operation(summary = "Search Salary Categories", description = "Search and filter salary categories with pagination")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchCategories(
            @Parameter(description = "Search term for category name") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "categoryName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        
        Page<MasterSalaryCategoryResponse> categories = categoryService.searchCategories(searchTerm, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("content", categories.getContent());
        response.put("totalElements", categories.getTotalElements());
        response.put("totalPages", categories.getTotalPages());
        response.put("currentPage", categories.getNumber());
        response.put("pageSize", categories.getSize());
        
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Salary Category by ID")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<MasterSalaryCategoryResponse>> getById(@PathVariable(name = "id") Integer id) {
        MasterSalaryCategoryResponse response = categoryService.getCategoryById(id);
        return ResponseEntity.ok(ApiResponse.success("Salary category fetched successfully", response));
    }

    @GetMapping("/{id}/variables")
    @Operation(
        summary = "Get Category with Child Variables",
        description = "Fetch a salary category with all its child variables, values, and types. " +
                      "Perfect for salary structure setup and assignments."
    )
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Object>> getCategoryVariables(@PathVariable(name = "id") Integer id) {
        var response = categoryService.getCategoryWithVariables(id);
        return ResponseEntity.ok(ApiResponse.success("Category variables fetched successfully", response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Salary Category")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Integer id) {
        categoryService.deleteCategory(id);
        return ResponseEntity.ok(ApiResponse.success("Salary category deleted successfully", null));
    }
}

