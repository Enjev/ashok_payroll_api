package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.tams.ShiftRosterRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRosterResponse;
import com.jeevantech.payroll.service.attendance.ShiftRosterService;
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

@RestController
@RequestMapping("/api/v1/shifts/roster")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Shift Roster Management", description = "APIs for managing employee shift rosters")
public class ShiftRosterController {

    private final ShiftRosterService shiftRosterService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('SHIFT:VIEW_ALL', 'SHIFT_ROSTER:VIEW_ALL')")
    @Operation(summary = "Get all roster entries", description = "Retrieve all shift roster assignments with pagination")
    public ResponseEntity<ApiResponse<Page<ShiftRosterResponse>>> getAllRosters(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "sortBy", defaultValue = "createdDateTime") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        return ResponseEntity.ok(ApiResponse.success(shiftRosterService.getAllRosters(pageable)));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('SHIFT:VIEW_ALL', 'SHIFT_ROSTER:VIEW_ALL')")
    @Operation(summary = "Search roster entries", description = "Search and filter shift roster assignments")
    public ResponseEntity<ApiResponse<Page<ShiftRosterResponse>>> searchRosters(
            @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @RequestParam(name = "branchId", required = false) Integer branchId,
            @RequestParam(name = "divisionId", required = false) Integer divisionId,
            @Parameter(description = "Only rosters on this shift")
            @RequestParam(name = "shiftId", required = false) Integer shiftId,
            @RequestParam(name = "deptId", required = false) Integer deptId,
            @RequestParam(name = "designationId", required = false) Integer designationId,
            @RequestParam(name = "salaryCategoryId", required = false) Integer salaryCategoryId,
            @RequestParam(name = "gender", required = false) String gender,
            @RequestParam(name = "accommodationId", required = false) Integer accommodationId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "sortBy", defaultValue = "createdDateTime") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        return ResponseEntity.ok(ApiResponse.success(
                shiftRosterService.searchRosters(searchTerm, branchId, divisionId, shiftId, deptId, designationId, salaryCategoryId,
                        gender, accommodationId, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('SHIFT:VIEW_ALL', 'SHIFT_ROSTER:VIEW_ALL')")
    @Operation(summary = "Get roster by ID", description = "Retrieve a specific shift roster assignment")
    public ResponseEntity<ApiResponse<ShiftRosterResponse>> getRosterById(@PathVariable(name = "id") Integer id) {
        return ResponseEntity.ok(ApiResponse.success(shiftRosterService.getRosterById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('SHIFT:CREATE', 'SHIFT:ASSIGN', 'SHIFT_ROSTER:CREATE')")
    @Operation(summary = "Assign shift", description = "Assign a shift to an employee")
    public ResponseEntity<ApiResponse<ShiftRosterResponse>> createRoster(
            @Valid @RequestBody ShiftRosterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Shift assigned successfully", shiftRosterService.createRoster(request)));
    }

    @PostMapping("/bulk")
    @PreAuthorize("hasAnyAuthority('SHIFT:CREATE', 'SHIFT:ASSIGN', 'SHIFT_ROSTER:CREATE')")
    @Operation(summary = "Assign shift in bulk", description = "Assign a shift to multiple employees")
    public ResponseEntity<ApiResponse<java.util.List<ShiftRosterResponse>>> bulkCreateRoster(
            @Valid @RequestBody com.jeevantech.payroll.dto.request.tams.ShiftRosterBulkRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Shifts assigned successfully in bulk", shiftRosterService.bulkCreateRoster(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('SHIFT:UPDATE', 'SHIFT_ROSTER:UPDATE')")
    @Operation(summary = "Update roster assignment", description = "Update an existing shift assignment")
    public ResponseEntity<ApiResponse<ShiftRosterResponse>> updateRoster(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody ShiftRosterRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Shift assignment updated successfully",
                shiftRosterService.updateRoster(id, request)));
    }

    @PatchMapping("/{id}/lock")
    @PreAuthorize("hasAnyAuthority('SHIFT:UPDATE', 'SHIFT_ROSTER:UPDATE')")
    @Operation(summary = "Pin or release a shift assignment",
               description = "A locked assignment is skipped by the shift rotation job, so the employee "
                           + "stays on this shift while their team rotates.")
    public ResponseEntity<ApiResponse<ShiftRosterResponse>> setLocked(
            @PathVariable(name = "id") Integer id,
            @RequestParam(name = "locked") Boolean locked) {
        ShiftRosterResponse roster = shiftRosterService.setLocked(id, Boolean.TRUE.equals(locked));
        return ResponseEntity.ok(ApiResponse.success(
                Boolean.TRUE.equals(locked)
                        ? "Employee pinned to this shift; rotation will skip them"
                        : "Employee released; rotation will apply from the next rotation day",
                roster));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('SHIFT:DELETE', 'SHIFT_ROSTER:DELETE')")
    @Operation(summary = "Delete roster assignment", description = "Delete a shift assignment")
    public ResponseEntity<ApiResponse<Void>> deleteRoster(@PathVariable(name = "id") Integer id) {
        shiftRosterService.deleteRoster(id);
        return ResponseEntity.ok(ApiResponse.success("Shift assignment deleted successfully", null));
    }
}
