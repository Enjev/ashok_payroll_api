package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.WeekOffReportResponse;
import com.jeevantech.payroll.service.report.WeekOffReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports/week-off")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Week Off Report", description = "Active employees by their assigned week off day")
public class WeekOffReportController {

    private final WeekOffReportService weekOffReportService;

    @GetMapping
    @Operation(summary = "Week off report: head count per day and the employees assigned to each")
    @PreAuthorize("hasAnyAuthority('REPORT_ABSENTEEISM:VIEW_ALL', 'REPORT_ABSENTEEISM:EXPORT')")
    public ResponseEntity<ApiResponse<WeekOffReportResponse>> getWeekOffReport(
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String searchTerm) {
        return ResponseEntity.ok(ApiResponse.success("Week off report retrieved successfully",
                weekOffReportService.getReport(branchId, divisionId, departmentId, salaryCategoryId, day, searchTerm)));
    }
}
