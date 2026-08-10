package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.dashboard.DashboardResponse;
import com.jeevantech.payroll.service.dashboard.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<DashboardResponse.Summary>> getSummary(@RequestParam(required = false) String month) {
        if (month == null || month.isEmpty()) {
            month = java.time.YearMonth.now().toString();
        }
        return ResponseEntity.ok(ApiResponse.success(dashboardService.getSummary(month)));
    }

    @GetMapping("/chart")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<DashboardResponse.ChartItem>>> getChartData(@RequestParam(required = false) String month) {
        if (month == null || month.isEmpty()) {
            month = java.time.YearMonth.now().toString();
        }
        return ResponseEntity.ok(ApiResponse.success(dashboardService.getChartData(month)));
    }

    @GetMapping("/top-deductions")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<DashboardResponse.DeductionItem>>> getTopDeductions(@RequestParam(required = false) String month) {
        if (month == null || month.isEmpty()) {
            month = java.time.YearMonth.now().toString();
        }
        return ResponseEntity.ok(ApiResponse.success(dashboardService.getTopDeductions(month)));
    }

    @GetMapping("/recent-runs")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<DashboardResponse.RecentRun>>> getRecentRuns() {
        return ResponseEntity.ok(ApiResponse.success(dashboardService.getRecentRuns()));
    }
}
