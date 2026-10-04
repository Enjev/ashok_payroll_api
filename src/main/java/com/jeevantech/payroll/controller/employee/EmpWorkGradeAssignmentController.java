package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.employee.EmpWorkGradeAssignmentRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.employee.EmpWorkGradeAssignmentResponse;
import com.jeevantech.payroll.service.employee.EmpWorkGradeAssignmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/employee/grade-assignment")
@RequiredArgsConstructor
@Tag(name = "Employee Grade Assignment API", description = "API for managing employee grade assignments")
public class EmpWorkGradeAssignmentController {

    private final EmpWorkGradeAssignmentService service;

    @PostMapping
    @PreAuthorize("hasAuthority('GRADE_ASSIGNMENT:CREATE')")
    @Operation(summary = "Assign a grade to an employee")
    public ResponseEntity<ApiResponse<EmpWorkGradeAssignmentResponse>> assignGrade(
            @Valid @RequestBody EmpWorkGradeAssignmentRequest request) {
        return new ResponseEntity<>(
                ApiResponse.success("Grade assigned successfully", service.assignGrade(request)),
                HttpStatus.CREATED
        );
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('GRADE_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Update an employee's grade assignment")
    public ResponseEntity<ApiResponse<EmpWorkGradeAssignmentResponse>> updateAssignment(
            @PathVariable Long id,
            @Valid @RequestBody EmpWorkGradeAssignmentRequest request) {
        return ResponseEntity.ok(
                ApiResponse.success("Assignment updated successfully", service.updateAssignment(id, request))
        );
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('GRADE_ASSIGNMENT:VIEW_ALL')")
    @Operation(summary = "Get assignment by ID")
    public ResponseEntity<ApiResponse<EmpWorkGradeAssignmentResponse>> getAssignmentById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.getAssignmentById(id)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('GRADE_ASSIGNMENT:DELETE')")
    @Operation(summary = "Delete an assignment")
    public ResponseEntity<ApiResponse<Void>> deleteAssignment(@PathVariable Long id) {
        service.deleteAssignment(id);
        return ResponseEntity.ok(ApiResponse.success("Assignment deleted successfully", null));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('GRADE_ASSIGNMENT:VIEW_ALL')")
    @Operation(summary = "Search grade assignments")
    public ResponseEntity<ApiResponse<PagedResponse<EmpWorkGradeAssignmentResponse>>> searchAssignments(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer workGradeId,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "updatedDateTime") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        Page<EmpWorkGradeAssignmentResponse> results = service.searchAssignments(
                search, status, workGradeId, branchId, departmentId, divisionId,
                salaryCategoryId, gender, accommodationId, pageable);
        
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    @PutMapping("/bulk-status")
    @PreAuthorize("hasAuthority('GRADE_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Bulk update assignment statuses")
    public ResponseEntity<ApiResponse<Void>> bulkUpdateStatus(
            @RequestParam String status,
            @RequestBody java.util.List<Long> ids) {
        service.bulkUpdateStatus(ids, status);
        return ResponseEntity.ok(ApiResponse.success("Assignments updated successfully", null));
    }
}
