package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.employee.EmployeeSearchCriteria;
import com.jeevantech.payroll.dto.request.salary.AssignEmployeesRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.AllowanceDeductionPreviewService;
import com.jeevantech.payroll.service.salary.AllowanceDeductionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/allowance-deduction")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Allowance & Deductions", description = "Employee allowances and deductions management")
public class AllowanceDeductionController {

    private final AllowanceDeductionService service;
    private final AllowanceDeductionPreviewService previewService;

    // ============= Assignment Endpoints (Batch Model) =============

    @GetMapping("/assign-preview")
    @PreAuthorize("hasAnyAuthority('ALLOWANCE_DEDUCTION:VIEW_ALL', 'ALLOWANCE_DEDUCTION:CREATE')")
    @Operation(summary = "Preview calculated amounts per employee for a master variable",
               description = "Server-side calculation of mess fee / bus fee / attendance reward per employee " +
                       "for the given pay month. Returns only eligible employees (amount > 0), paginated " +
                       "AFTER the eligibility filter.")
    public ResponseEntity<ApiResponse<Map<String, Object>>> assignPreview(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "empNo") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(required = false) Integer variableId,
            @RequestParam(required = false) String payMonth) {

        if (variableId == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("variableId is required"));
        }

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();
        PageRequest pageable = PageRequest.of(Math.max(page, 0), PaginationConfig.capSize(Math.max(size, 1)), sort);

        EmployeeSearchCriteria criteria = EmployeeSearchCriteria.builder()
                .searchTerm(searchTerm)
                .departmentId(departmentId)
                .designationId(designationId)
                .branchId(branchId)
                .divisionId(divisionId)
                .categoryId(categoryId)
                .gender(gender)
                .accommodationId(accommodationId)
                // Already-assigned employees are not offered again for this variable + month.
                .excludeAssignedVariableId(variableId)
                .excludeAssignedPayMonth(payMonth != null && !payMonth.isBlank() ? payMonth.trim() : null)
                .build();

        Map<String, Object> body = previewService.preview(criteria, pageable, variableId, payMonth);
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @GetMapping("/assignments")
    @PreAuthorize("hasAnyAuthority('ALLOWANCE_DEDUCTION:VIEW_ALL', 'ALLOWANCE_DEDUCTION:CREATE')")
    @Operation(summary = "List all assignments (grouped by assignment ID) with optional filtering")
    public ResponseEntity<ApiResponse<Map<String, Object>>> listAssignments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String accommodation,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) String variableType,
            @RequestParam(required = false) String variableName,
            @RequestParam(required = false) String effectiveFromDate,
            @RequestParam(required = false) String payMonth) {

        Integer effectiveCategoryId = salaryCategoryId != null ? salaryCategoryId : categoryId;

        var pageData = service.listAssignments(
                PageRequest.of(page, PaginationConfig.capSize(size), Sort.by(Sort.Direction.DESC, "assignId").and(Sort.by(Sort.Direction.DESC, "id"))),
                searchTerm, departmentId, designationId, divisionId, effectiveCategoryId,
                gender, accommodation, branchId, variableType, variableName, effectiveFromDate, payMonth);
        Map<String, Object> body = new HashMap<>();
        body.put("content", pageData.getContent());
        body.put("totalElements", pageData.getTotalElements());
        body.put("totalPages", pageData.getTotalPages());
        body.put("currentPage", pageData.getNumber());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @GetMapping("/assignments/{assignmentId}")
    @PreAuthorize("hasAnyAuthority('ALLOWANCE_DEDUCTION:VIEW_ALL', 'ALLOWANCE_DEDUCTION:CREATE')")
    @Operation(summary = "Get assignment details with all assigned employees")
    public ResponseEntity<ApiResponse<Object>> getAssignmentDetails(@PathVariable Integer assignmentId) {
        return ResponseEntity.ok(ApiResponse.success(service.getAssignmentDetails(assignmentId)));
    }

    @PostMapping("/assign-employees")
    @PreAuthorize("hasAuthority('ALLOWANCE_DEDUCTION:CREATE')")
    @Operation(summary = "Assign multiple employees to a variable in ONE batch")
    public ResponseEntity<ApiResponse<Object>> assignEmployees(
            @Valid @RequestBody AssignEmployeesRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Assigned", service.assignEmployees(request)));
    }

    @PutMapping("/assignments/{assignmentId}")
    @PreAuthorize("hasAuthority('ALLOWANCE_DEDUCTION:CREATE')")
    @Operation(summary = "Update assignment (amount or status for all employees in batch)")
    public ResponseEntity<ApiResponse<Object>> updateAssignment(
            @PathVariable Integer assignmentId,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success("Updated", 
                service.updateAssignment(assignmentId, amount, status)));
    }

    @DeleteMapping("/assignments/{assignmentId}")
    @PreAuthorize("hasAuthority('ALLOWANCE_DEDUCTION:DELETE')")
    @Operation(summary = "Delete entire assignment (all employees in batch)")
    public ResponseEntity<ApiResponse<Object>> removeAssignment(@PathVariable Integer assignmentId) {
        service.removeAssignment(assignmentId);
        return ResponseEntity.ok(ApiResponse.success("Removed"));
    }

    @DeleteMapping("/assignments/{assignmentId}/employees/{empNo}")
    @PreAuthorize("hasAuthority('ALLOWANCE_DEDUCTION:DELETE')")
    @Operation(summary = "Remove single employee from assignment")
    public ResponseEntity<ApiResponse<Object>> removeEmployeeFromAssignment(
            @PathVariable Integer assignmentId,
            @PathVariable String empNo) {
        service.removeEmployeeFromAssignment(assignmentId, empNo);
        return ResponseEntity.ok(ApiResponse.success("Employee removed from assignment"));
    }

    // Client payload note:
    // variableName is required by the request DTO for display/reference,
    // and is stored with variableId and variableType in each assignment row.
}
