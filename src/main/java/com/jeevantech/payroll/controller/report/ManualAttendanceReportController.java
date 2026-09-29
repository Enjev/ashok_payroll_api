package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.ManualAttendanceReportResponse;
import com.jeevantech.payroll.service.report.ManualAttendanceReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/manual-attendance-report")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Manual Attendance Report", description = "APIs for manual attendance punch report")
public class ManualAttendanceReportController {

    private final ManualAttendanceReportService manualAttendanceReportService;

    @GetMapping
    @Operation(summary = "Get Manual Attendance Report records")
    @PreAuthorize("hasAuthority('REPORT_MANUAL_ATTENDANCE:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<ManualAttendanceReportResponse>>> getManualAttendanceReport(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String punchDirection,
            @RequestParam(required = false) String searchTerm) {

        List<ManualAttendanceReportResponse> data = manualAttendanceReportService.getManualAttendanceReport(
                startDate,
                endDate,
                branchId,
                divisionId,
                departmentId,
                designationId,
                salaryCategoryId,
                shiftId,
                punchDirection,
                searchTerm);

        return ResponseEntity.ok(ApiResponse.success("Manual attendance report retrieved successfully", data));
    }
}
