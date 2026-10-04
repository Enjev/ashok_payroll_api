package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.MasterVariableRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.MasterVariableResponse;
import com.jeevantech.payroll.service.master.MasterVariableService;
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
@RequestMapping("/api/v1/master/variable")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Variable Management", description = "Master variable management APIs")
public class MasterVariableController {

    private final MasterVariableService masterVariableService;

    // Variables expose the pay structure: only used by payroll-settings screens
    // (salary category, deductions, rewards) and salary assignment.
    @GetMapping
    @PreAuthorize("hasAnyAuthority('PAYROLL_SETTINGS:VIEW_ALL','SALARY_ASSIGNMENT:VIEW_ALL')")
    @Operation(summary = "Get all variables", description = "Retrieve all variable master entries")
    public ResponseEntity<ApiResponse<List<MasterVariableResponse>>> getAllVariables() {
        List<MasterVariableResponse> variables = masterVariableService.getAllVariables();
        return ResponseEntity.ok(ApiResponse.success(variables));
    }
    
    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('PAYROLL_SETTINGS:VIEW_ALL','SALARY_ASSIGNMENT:VIEW_ALL')")
    @Operation(summary = "Search Variables", description = "Search variables with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchVariables(
            @Parameter(description = "Search term for variable name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "variableName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        
        Page<MasterVariableResponse> variables = masterVariableService.searchVariables(searchTerm, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("content", variables.getContent());
        response.put("totalElements", variables.getTotalElements());
        response.put("totalPages", variables.getTotalPages());
        response.put("currentPage", variables.getNumber());
        response.put("pageSize", variables.getSize());
        
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get variable by ID", description = "Retrieve a specific variable master by ID")
    public ResponseEntity<ApiResponse<MasterVariableResponse>> getVariableById(
            @Parameter(description = "Variable ID") @PathVariable Integer id) {
        MasterVariableResponse variable = masterVariableService.getVariableById(id);
        return ResponseEntity.ok(ApiResponse.success(variable));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create variable", description = "Create a new variable master entry")
    public ResponseEntity<ApiResponse<MasterVariableResponse>> createVariable(
            @Valid @RequestBody MasterVariableRequest request) {
        MasterVariableResponse variable = masterVariableService.createOrUpdateVariable(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Variable created successfully", variable));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update variable", description = "Update an existing variable master entry")
    public ResponseEntity<ApiResponse<MasterVariableResponse>> updateVariable(
            @Parameter(description = "Variable ID") @PathVariable Integer id,
            @Valid @RequestBody MasterVariableRequest request) {
        request.setId(id); // Ensure ID is set
        MasterVariableResponse variable = masterVariableService.createOrUpdateVariable(request);
        return ResponseEntity.ok(ApiResponse.success("Variable updated successfully", variable));
    }

}

