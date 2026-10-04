package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.service.employee.PerformanceDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/dashboard/performance")
@RequiredArgsConstructor
public class PerformanceDashboardController {

    private final PerformanceDashboardService dashboardService;

    @GetMapping("/data")
    @PreAuthorize("hasAuthority('PERFORMANCE_DASHBOARD:VIEW_ALL')")
    public ResponseEntity<List<MachineAssignmentResponse>> getDashboardData(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
            
        return ResponseEntity.ok(dashboardService.getDashboardDataByRange(
                startDate, endDate, branchId, departmentId, designationId, shiftId));
    }

    @GetMapping("/task-data")
    @PreAuthorize("hasAuthority('PERFORMANCE_DASHBOARD:VIEW_ALL')")
    public ResponseEntity<List<com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow>> getTaskData(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId) {

        return ResponseEntity.ok(dashboardService.getTaskDataByRange(
                startDate, endDate, branchId, departmentId, designationId));
    }
}
