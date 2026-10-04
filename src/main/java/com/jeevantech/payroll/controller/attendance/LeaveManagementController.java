package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.*;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.*;
import com.jeevantech.payroll.service.attendance.LeaveManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST Controller for Leave Types, Holidays, and Leave Balance Management.
 * 
 * Note: Leave Request APIs have been moved to LeaveRequestController
 * which uses the simplified single-table approach following market standards.
 * 
 * @see LeaveRequestController for leave request management
 */
@RestController
@RequestMapping("/api/v1/leave")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Leave Management", description = "APIs for managing leave types, holidays, and balances")
public class LeaveManagementController {

    private final LeaveManagementService leaveManagementService;

    // ==================== Leave Type APIs ====================

    @PostMapping("/types")
    @PreAuthorize("hasAuthority('LEAVE_TYPE:CREATE')")
    @Operation(summary = "Create leave type", description = "Create a new leave type")
    public ResponseEntity<ApiResponse<LeaveTypeResponse>> createLeaveType(
            @Valid @RequestBody LeaveTypeRequest request) {
        LeaveTypeResponse leaveType = leaveManagementService.createLeaveType(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Leave type created successfully", leaveType));
    }

    @PutMapping("/types/{leaveTypeId}")
    @PreAuthorize("hasAuthority('LEAVE_TYPE:UPDATE')")
    @Operation(summary = "Update leave type", description = "Update an existing leave type")
    public ResponseEntity<ApiResponse<LeaveTypeResponse>> updateLeaveType(
            @Parameter(description = "Leave Type ID") @PathVariable("leaveTypeId") Integer leaveTypeId,
            @Valid @RequestBody LeaveTypeRequest request) {
        LeaveTypeResponse leaveType = leaveManagementService.updateLeaveType(leaveTypeId, request);
        return ResponseEntity.ok(ApiResponse.success("Leave type updated successfully", leaveType));
    }

    @GetMapping("/types")
    @PreAuthorize("hasAuthority('LEAVE_TYPE:VIEW_ALL')")
    @Operation(summary = "Get leave types with search", description = "Retrieve leave types with optional search and status filtering")
    public ResponseEntity<ApiResponse<List<LeaveTypeResponse>>> getAllLeaveTypes(
            @Parameter(description = "Search term for code or name") @RequestParam(value = "search", required = false) String search,
            @Parameter(description = "Filter by active status") @RequestParam(value = "isActive", required = false) Boolean isActive) {
        List<LeaveTypeResponse> leaveTypes = leaveManagementService.getAllLeaveTypes(search, isActive);
        return ResponseEntity.ok(ApiResponse.success(leaveTypes));
    }

    @GetMapping("/types/active")
    @PreAuthorize("hasAuthority('LEAVE_TYPE:VIEW_ALL')")
    @Operation(summary = "Get active leave types", description = "Retrieve all active leave types")
    public ResponseEntity<ApiResponse<List<LeaveTypeResponse>>> getActiveLeaveTypes() {
        List<LeaveTypeResponse> leaveTypes = leaveManagementService.getActiveLeaveTypes();
        return ResponseEntity.ok(ApiResponse.success(leaveTypes));
    }

    @GetMapping("/types/{leaveTypeId}")
    @PreAuthorize("hasAuthority('LEAVE_TYPE:VIEW_ALL')")
    @Operation(summary = "Get leave type by ID", description = "Retrieve a leave type by its ID")
    public ResponseEntity<ApiResponse<LeaveTypeResponse>> getLeaveTypeById(
            @Parameter(description = "Leave Type ID") @PathVariable("leaveTypeId") Integer leaveTypeId) {
        LeaveTypeResponse leaveType = leaveManagementService.getLeaveTypeById(leaveTypeId);
        return ResponseEntity.ok(ApiResponse.success(leaveType));
    }

    // ==================== Holiday APIs ====================

    @PostMapping("/holidays")
    @PreAuthorize("hasAuthority('HOLIDAY:CREATE')")
    @Operation(summary = "Create holiday", description = "Create a new holiday")
    public ResponseEntity<ApiResponse<HolidayResponse>> createHoliday(
            @Valid @RequestBody HolidayRequest request) {
        HolidayResponse holiday = leaveManagementService.createHoliday(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Holiday created successfully", holiday));
    }

    @GetMapping("/holidays/branch/{branchId}")
    @PreAuthorize("hasAuthority('HOLIDAY:VIEW_ALL')")
    @Operation(summary = "Get holidays by branch", description = "Retrieve all holidays for a branch")
    public ResponseEntity<ApiResponse<List<HolidayResponse>>> getHolidaysByBranch(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId) {
        List<HolidayResponse> holidays = leaveManagementService.getHolidaysByBranch(branchId);
        return ResponseEntity.ok(ApiResponse.success(holidays));
    }

    @GetMapping("/holidays/branch/{branchId}/year/{year}")
    @PreAuthorize("hasAuthority('HOLIDAY:VIEW_ALL')")
    @Operation(summary = "Get holidays by branch and year", description = "Retrieve holidays for a branch in a specific year")
    public ResponseEntity<ApiResponse<List<HolidayResponse>>> getHolidaysByBranchAndYear(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId,
            @Parameter(description = "Year") @PathVariable("year") Integer year) {
        List<HolidayResponse> holidays = leaveManagementService.getHolidaysByBranchAndYear(branchId, year);
        return ResponseEntity.ok(ApiResponse.success(holidays));
    }

    @GetMapping("/holidays/search")
    @PreAuthorize("hasAuthority('HOLIDAY:VIEW_ALL')")
    @Operation(summary = "Search holidays with filters", description = "Search holidays by branch, year, month, and name")
    public ResponseEntity<ApiResponse<List<HolidayResponse>>> searchHolidays(
            @Parameter(description = "Branch ID") @RequestParam("branchId") Integer branchId,
            @Parameter(description = "Year") @RequestParam("year") Integer year,
            @Parameter(description = "Month (0-11)") @RequestParam(value = "month", required = false) Integer month,
            @Parameter(description = "Search term") @RequestParam(value = "search", required = false) String search) {
        List<HolidayResponse> holidays = leaveManagementService.filterHolidays(branchId, year, month, search);
        return ResponseEntity.ok(ApiResponse.success(holidays));
    }

    @PutMapping("/holidays/{holidayId}")
    @PreAuthorize("hasAuthority('HOLIDAY:UPDATE')")
    @Operation(summary = "Update holiday", description = "Update an existing holiday")
    public ResponseEntity<ApiResponse<HolidayResponse>> updateHoliday(
            @Parameter(description = "Holiday ID") @PathVariable("holidayId") Integer holidayId,
            @Valid @RequestBody HolidayRequest request) {
        HolidayResponse holiday = leaveManagementService.updateHoliday(holidayId, request);
        return ResponseEntity.ok(ApiResponse.success("Holiday updated successfully", holiday));
    }

    @DeleteMapping("/holidays/{holidayId}")
    @PreAuthorize("hasAuthority('HOLIDAY:DELETE')")
    @Operation(summary = "Delete holiday", description = "Delete a holiday")
    public ResponseEntity<ApiResponse<Void>> deleteHoliday(
            @Parameter(description = "Holiday ID") @PathVariable("holidayId") Integer holidayId) {
        leaveManagementService.deleteHoliday(holidayId);
        return ResponseEntity.ok(ApiResponse.success("Holiday deleted successfully", null));
    }

    @GetMapping("/holidays/branch/{branchId}/year/{year}/restricted")
    @PreAuthorize("hasAuthority('HOLIDAY:VIEW_ALL')")
    @Operation(summary = "Get restricted holidays", description = "Retrieve restricted (optional) holidays for a branch in a specific year")
    public ResponseEntity<ApiResponse<List<HolidayResponse>>> getRestrictedHolidays(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId,
            @Parameter(description = "Year") @PathVariable("year") Integer year) {
        List<HolidayResponse> holidays = leaveManagementService.getRestrictedHolidaysByBranchAndYear(branchId, year);
        return ResponseEntity.ok(ApiResponse.success(holidays));
    }

    @GetMapping("/holidays/branch/{branchId}/year/{year}/mandatory")
    @PreAuthorize("hasAuthority('HOLIDAY:VIEW_ALL')")
    @Operation(summary = "Get mandatory holidays", description = "Retrieve mandatory (non-restricted) holidays for a branch in a specific year")
    public ResponseEntity<ApiResponse<List<HolidayResponse>>> getMandatoryHolidays(
            @Parameter(description = "Branch ID") @PathVariable("branchId") Integer branchId,
            @Parameter(description = "Year") @PathVariable("year") Integer year) {
        List<HolidayResponse> holidays = leaveManagementService.getMandatoryHolidaysByBranchAndYear(branchId, year);
        return ResponseEntity.ok(ApiResponse.success(holidays));
    }

    // ==================== Leave Balance APIs ====================

    @GetMapping("/balance/{empNo}")
    @PreAuthorize("hasAnyAuthority('LEAVE_BALANCE:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:ADMIN') or (hasAnyAuthority('LEAVE_BALANCE:VIEW_OWN', 'LEAVE:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Get leave balance (batch)", description = "Retrieve leave balance for all leave types for an employee, including pending and remaining counts.")
    public ResponseEntity<ApiResponse<List<LeaveBalanceResponse>>> getLeaveBalance(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Financial Year (e.g., 2024-25)") @RequestParam("financialYear") String financialYear) {
        List<LeaveBalanceResponse> balances = leaveManagementService.getLeaveBalanceWithPending(empNo, financialYear);
        return ResponseEntity.ok(ApiResponse.success(balances));
    }

    @PostMapping("/balance/initialize")
    @PreAuthorize("hasAuthority('LEAVE:ADMIN')")
    @Operation(summary = "Initialize leave balance", description = "Initialize leave balance for an employee")
    public ResponseEntity<ApiResponse<LeaveBalanceResponse>> initializeLeaveBalance(
            @Parameter(description = "Employee Number") @RequestParam("empNo") String empNo,
            @Parameter(description = "Leave Type ID") @RequestParam("leaveTypeId") Integer leaveTypeId,
            @Parameter(description = "Financial Year") @RequestParam("financialYear") String financialYear) {
        LeaveBalanceResponse balance = leaveManagementService.initializeLeaveBalance(empNo, leaveTypeId, financialYear);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Leave balance initialized successfully", balance));
    }
}
