package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.employee.WorkValidationGroupBy;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse;
import com.jeevantech.payroll.dto.response.employee.WorkValidationResponse;
import com.jeevantech.payroll.service.employee.WorkValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import java.time.LocalDate;
import java.util.List;
import com.jeevantech.payroll.dto.response.ApiResponse;

/**
 * REST controller for the Work Validation Report.
 *
 * <p>GET /api/v1/dashboard/work-validation/data
 *
 * <p>Required params: startDate, endDate
 * <p>Optional params: includeAbsent (default false), departmentId, shiftId, categoryName,
 * groupBy (OVERALL, CATEGORY or SHIFT)
 */
@RestController
@RequestMapping("/api/v1/dashboard/work-validation")
@RequiredArgsConstructor
public class WorkValidationController {

    private final WorkValidationService workValidationService;

    @GetMapping("/data")
    @PreAuthorize("hasAuthority('REPORT_WORK_VALIDATION:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Page<WorkValidationResponse>>> getWorkValidationReport(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false, defaultValue = "false") boolean includeAbsent,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String attendanceStatus,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) WorkValidationGroupBy groupBy,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {

        Pageable pageable = (page != null && size != null)
                ? PageRequest.of(page, PaginationConfig.capSize(size))
                : PageRequest.of(0, Integer.MAX_VALUE);

        Page<WorkValidationResponse> data = workValidationService.getWorkValidationReport(
                startDate, endDate, includeAbsent, branchId, divisionId, departmentId, shiftId, categoryName, status, attendanceStatus, searchTerm, groupBy, pageable);

        return ResponseEntity.ok(ApiResponse.success("Work validation report retrieved successfully", data));
    }
    
    /** The report in groups with totals at every level; same filters, not paged. */
    @GetMapping("/grouped")
    @PreAuthorize("hasAuthority('REPORT_WORK_VALIDATION:VIEW_ALL')")
    public ResponseEntity<ApiResponse<WorkValidationGroupedResponse>> getWorkValidationReportGrouped(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false, defaultValue = "false") boolean includeAbsent,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String attendanceStatus,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) WorkValidationGroupBy groupBy) {

        return ResponseEntity.ok(ApiResponse.success("Work validation report retrieved successfully",
                workValidationService.getWorkValidationReportGrouped(
                        startDate, endDate, includeAbsent, branchId, divisionId, departmentId, shiftId,
                        categoryName, status, attendanceStatus, searchTerm, groupBy)));
    }

    @GetMapping("/data/all")
    @PreAuthorize("hasAnyAuthority('REPORT_WORK_VALIDATION:EXPORT', 'REPORT_WORK_VALIDATION:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<WorkValidationResponse>>> getWorkValidationReportAll(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false, defaultValue = "false") boolean includeAbsent,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String attendanceStatus,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) WorkValidationGroupBy groupBy) {

        List<WorkValidationResponse> data = workValidationService.getWorkValidationReportAll(
                startDate, endDate, includeAbsent, branchId, divisionId, departmentId, shiftId, categoryName, status, attendanceStatus, searchTerm, groupBy);

        return ResponseEntity.ok(ApiResponse.success("Work validation export data retrieved successfully", data));
    }
}
