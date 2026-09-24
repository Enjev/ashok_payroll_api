package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.response.employee.WorkValidationResponse;
import com.jeevantech.payroll.service.employee.WorkValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * REST controller for the Work Validation Report.
 *
 * <p>GET /api/v1/dashboard/work-validation/data
 *
 * <p>Required params: startDate, endDate
 * <p>Optional params: includeAbsent (default false), departmentId, shiftId, categoryName
 */
@RestController
@RequestMapping("/api/v1/dashboard/work-validation")
@RequiredArgsConstructor
public class WorkValidationController {

    private final WorkValidationService workValidationService;

    @GetMapping("/data")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_ALL', 'WORKER:VIEW_ALL', 'DASHBOARD:VIEW_ALL')")
    public ResponseEntity<List<WorkValidationResponse>> getWorkValidationReport(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false, defaultValue = "false") boolean includeAbsent,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String attendanceStatus) {

        List<WorkValidationResponse> data = workValidationService.getWorkValidationReport(
                startDate, endDate, includeAbsent, branchId, divisionId, departmentId, shiftId, categoryName, status, attendanceStatus);

        return ResponseEntity.ok(data);
    }
}
