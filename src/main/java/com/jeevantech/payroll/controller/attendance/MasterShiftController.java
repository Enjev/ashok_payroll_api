package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.master.ShiftMasterRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.ShiftMasterResponse;
import com.jeevantech.payroll.service.attendance.MasterShiftService;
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
@RequestMapping("/api/v1/master/shift")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Shift Management", description = "Master shift management APIs")
public class MasterShiftController {

    private final MasterShiftService masterShiftService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get all shifts", description = "Retrieve all shift master entries")
    public ResponseEntity<ApiResponse<List<ShiftMasterResponse>>> getAllShifts() {
        List<ShiftMasterResponse> shifts = masterShiftService.getAllShifts();
        return ResponseEntity.ok(ApiResponse.success(shifts));
    }

    @GetMapping("/active-list")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get active shifts", description = "Retrieve all active shift master entries")
    public ResponseEntity<ApiResponse<List<ShiftMasterResponse>>> getActiveShifts() {
        List<ShiftMasterResponse> shifts = masterShiftService.getActiveShifts();
        return ResponseEntity.ok(ApiResponse.success(shifts));
    }
    
    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Search Shifts", description = "Search shifts with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchShifts(
            @Parameter(description = "Search term for shift name or code") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Filter by active status") @RequestParam(name = "isActive", required = false) Boolean isActive,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "shiftName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        
        Page<ShiftMasterResponse> shifts = masterShiftService.searchShifts(searchTerm, isActive, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("content", shifts.getContent());
        response.put("totalElements", shifts.getTotalElements());
        response.put("totalPages", shifts.getTotalPages());
        response.put("currentPage", shifts.getNumber());
        response.put("pageSize", shifts.getSize());
        
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get shift by ID", description = "Retrieve a specific shift master by ID")
    public ResponseEntity<ApiResponse<ShiftMasterResponse>> getShiftById(
            @Parameter(description = "Shift ID") @PathVariable(name = "id") Integer id) {
        ShiftMasterResponse shift = masterShiftService.getShiftById(id);
        return ResponseEntity.ok(ApiResponse.success(shift));
    }

    @GetMapping("/code/{shiftCode}")
    @PreAuthorize("hasAnyAuthority('MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE', 'VIEW_MASTERS', 'MANAGE_MASTERS')")
    @Operation(summary = "Get shift by code", description = "Retrieve a specific shift master by code")
    public ResponseEntity<ApiResponse<ShiftMasterResponse>> getShiftByCode(
            @Parameter(description = "Shift Code") @PathVariable(name = "shiftCode") String shiftCode) {
        ShiftMasterResponse shift = masterShiftService.getShiftByCode(shiftCode);
        return ResponseEntity.ok(ApiResponse.success(shift));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('MASTER:CREATE', 'MANAGE_MASTERS')")
    @Operation(summary = "Create shift", description = "Create a new shift master entry")
    public ResponseEntity<ApiResponse<ShiftMasterResponse>> createShift(
            @Valid @RequestBody ShiftMasterRequest request) {
        ShiftMasterResponse shift = masterShiftService.createShift(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Shift created successfully", shift));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('MASTER:UPDATE', 'MANAGE_MASTERS')")
    @Operation(summary = "Update shift", description = "Update an existing shift master entry")
    public ResponseEntity<ApiResponse<ShiftMasterResponse>> updateShift(
            @Parameter(description = "Shift ID") @PathVariable(name = "id") Integer id,
            @Valid @RequestBody ShiftMasterRequest request) {
        ShiftMasterResponse shift = masterShiftService.updateShift(id, request);
        return ResponseEntity.ok(ApiResponse.success("Shift updated successfully", shift));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('MASTER:UPDATE', 'MANAGE_MASTERS')")
    @Operation(summary = "Update shift status", description = "Activate or deactivate a shift")
    public ResponseEntity<ApiResponse<ShiftMasterResponse>> updateStatus(
            @Parameter(description = "Shift ID") @PathVariable(name = "id") Integer id,
            @Parameter(description = "Active status") @RequestParam(name = "isActive") Boolean isActive) {
        ShiftMasterResponse shift = masterShiftService.updateStatus(id, isActive);
        return ResponseEntity.ok(ApiResponse.success("Shift status updated successfully", shift));
    }
}

