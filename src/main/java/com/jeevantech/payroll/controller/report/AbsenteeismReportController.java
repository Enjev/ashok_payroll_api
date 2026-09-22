package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.AbsenteeismReportResponse;
import com.jeevantech.payroll.service.report.AbsenteeismReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
@RequestMapping("/api/v1/reports/absenteeism")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance and Exception Report", description = "Absenteeism, Late-In, Early-Out, and related exception reports")
public class AbsenteeismReportController {

    private final AbsenteeismReportService absenteeismReportService;

    @GetMapping
    @Operation(
        summary = "Get Attendance and Exception Report",
        description = "Returns per-employee exception summaries for the chosen query type and date range. " +
            "Query types: CONTINUOUS, TOTAL_IN_PERIOD, LATE_IN, EARLY_OUT, LATE_OUT, EARLY_IN. " +
            "The threshold parameter is only meaningful for CONTINUOUS and TOTAL_IN_PERIOD. " +
            "All other types return every employee with at least one occurrence."
    )
    @PreAuthorize("hasAuthority('ATTENDANCE:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<AbsenteeismReportResponse>>> getAbsenteeismReport(
            @Parameter(description = "CONTINUOUS, TOTAL_IN_PERIOD, LATE_IN, EARLY_OUT, LATE_OUT, EARLY_IN", required = true)
            @RequestParam String queryType,

            @Parameter(description = "Report start date (inclusive), format: YYYY-MM-DD", required = true)
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,

            @Parameter(description = "Report end date (inclusive), format: YYYY-MM-DD", required = true)
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,

            @Parameter(description = "Minimum consecutive or total absent days (only for CONTINUOUS and TOTAL_IN_PERIOD). Default: 3")
            @RequestParam(defaultValue = "3") int threshold,

            @Parameter(description = "Filter by branch ID")
            @RequestParam(required = false) Integer branchId,

            @Parameter(description = "Filter by division lookup ID")
            @RequestParam(required = false) Integer divisionId,

            @Parameter(description = "Filter by department lookup ID")
            @RequestParam(required = false) Integer departmentId,

            @Parameter(description = "Filter by designation lookup ID")
            @RequestParam(required = false) Integer designationId,

            @Parameter(description = "Filter by salary category ID")
            @RequestParam(required = false) Integer categoryId,

            @Parameter(description = "Filter by shift ID")
            @RequestParam(required = false) Integer shiftId
    ) {
        List<AbsenteeismReportResponse> data = absenteeismReportService.getReport(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId);

        return ResponseEntity.ok(
                ApiResponse.success("Attendance and Exception report retrieved successfully", data));
    }
}