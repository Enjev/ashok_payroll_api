package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.master.TravelDeductionDTO;
import com.jeevantech.payroll.dto.request.employee.TravelDeductionAssignmentRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.employee.TravelDeductionAssignmentResponse;
import com.jeevantech.payroll.service.master.TravelDeductionAssignmentService;
import com.jeevantech.payroll.service.master.TravelDeductionService;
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
import org.springframework.format.annotation.DateTimeFormat;
import com.jeevantech.payroll.dto.response.PagedResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/master/travel-deduction")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Travel Deduction Master", description = "APIs for managing Travel Deduction Rules and Employee Assignments")
public class TravelDeductionController {

    private final TravelDeductionService service;
    private final TravelDeductionAssignmentService assignmentService;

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
        request.setId(id);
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
    public ResponseEntity<ApiResponse<PagedResponse<TravelDeductionDTO>>> search(
            @Parameter(description = "Search term") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Category ID") @RequestParam(name = "categoryId", required = false) Integer categoryId,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "id") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        int cappedSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, cappedSize, sort);
        Page<TravelDeductionDTO> deductions = service.searchTravelDeductions(searchTerm, categoryId, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(deductions)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Travel Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Integer id) {
        service.deleteTravelDeduction(id);
        return ResponseEntity.ok(ApiResponse.success("Travel deduction deleted successfully", null));
    }

    // ================= Employee Assignment Endpoints =================

    @PostMapping("/{id}/assignments")
    @Operation(summary = "Assign Multiple Employees to Travel Deduction")
    @PreAuthorize("hasAnyAuthority('PAYROLL_SETTINGS:CREATE', 'PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<List<TravelDeductionAssignmentResponse>>> assignEmployees(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody TravelDeductionAssignmentRequest request) {
        List<TravelDeductionAssignmentResponse> responses = assignmentService.assignEmployees(id, request);
        return ResponseEntity.ok(ApiResponse.success("Employees assigned to travel deduction successfully", responses));
    }

    @GetMapping("/{id}/assignments")
    @Operation(summary = "Get Assigned Employees for Travel Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PagedResponse<TravelDeductionAssignmentResponse>>> getAssignments(
            @PathVariable(name = "id") Integer id,
            @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @RequestParam(name = "departmentId", required = false) Integer departmentId,
            @RequestParam(name = "branchId", required = false) Integer branchId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "sortBy", defaultValue = "id") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        Page<TravelDeductionAssignmentResponse> assignments = assignmentService.getAssignments(
                id, searchTerm, departmentId, branchId, status, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(assignments)));
    }

    @PutMapping("/{id}/assignments/{assignmentId}/end")
    @Operation(summary = "Set the last travel date of an employee's travel period")
    @PreAuthorize("hasAnyAuthority('PAYROLL_SETTINGS:UPDATE', 'PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<TravelDeductionAssignmentResponse>> endAssignment(
            @PathVariable(name = "id") Integer id,
            @PathVariable(name = "assignmentId") Long assignmentId,
            @RequestParam(name = "lastTravelDate")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lastTravelDate) {
        return ResponseEntity.ok(ApiResponse.success("Travel end date saved",
                assignmentService.endAssignment(id, assignmentId, lastTravelDate)));
    }

    @GetMapping("/report")
    @Operation(summary = "Bus travel report: travel periods of all employees")
    @PreAuthorize("hasAnyAuthority('REPORT_ALLOWANCE_DEDUCTION:VIEW_ALL', 'PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PagedResponse<TravelDeductionAssignmentResponse>>> report(
            @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @RequestParam(name = "departmentId", required = false) Integer departmentId,
            @RequestParam(name = "branchId", required = false) Integer branchId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size),
                Sort.by(Sort.Order.asc("employee.empNo"), Sort.Order.desc("effectiveFrom")));
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(
                assignmentService.getReport(searchTerm, departmentId, branchId, status, from, to, pageable))));
    }

    @DeleteMapping("/{id}/assignments/{assignmentId}")
    @Operation(summary = "Remove Employee Assignment from Travel Deduction")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> removeAssignment(
            @PathVariable(name = "id") Integer id,
            @PathVariable(name = "assignmentId") Long assignmentId) {
        assignmentService.removeAssignment(id, assignmentId);
        return ResponseEntity.ok(ApiResponse.success("Employee removed from travel deduction successfully", null));
    }

    @GetMapping("/assigned-emp-nos")
    @Operation(summary = "Get List of All Assigned Employee Numbers across Travel Deductions")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<String>>> getAllAssignedEmpNos() {
        List<String> empNos = assignmentService.getAllAssignedEmpNos();
        return ResponseEntity.ok(ApiResponse.success(empNos));
    }

    @GetMapping("/{id}/assigned-emp-nos")
    @Operation(summary = "Get List of Assigned Employee Numbers")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<String>>> getAssignedEmpNos(@PathVariable(name = "id") Integer id) {
        List<String> empNos = assignmentService.getAssignedEmpNos(id);
        return ResponseEntity.ok(ApiResponse.success(empNos));
    }
}
