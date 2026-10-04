package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.DivisionWorkAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.ShiftManpowerAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.RecruitmentAlertResponse;
import com.jeevantech.payroll.dto.response.dashboard.TurnoverComparisonResponse;
import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse.CardAnalyticsData;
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

    @GetMapping("/analytics/all")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<DashboardAnalyticsResponse>> getAnalyticsAll(
            @RequestParam(required = false, defaultValue = "gender") String dimension,
            @RequestParam(required = false) String date) {
        return ResponseEntity.ok(ApiResponse.success(dashboardService.getAnalyticsAll(dimension, date)));
    }

    @GetMapping("/analytics/card")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<CardAnalyticsData>> getCardAnalytics(
            @RequestParam String cardKey,
            @RequestParam(required = false, defaultValue = "gender") String dimension,
            @RequestParam(required = false) String date) {
        return ResponseEntity.ok(ApiResponse.success(dashboardService.getCardAnalytics(cardKey, dimension, date)));
    }

    @GetMapping("/division-work-analytics")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<DivisionWorkAnalyticsResponse>> getDivisionWorkAnalytics(
            @RequestParam(required = false, defaultValue = "previous_day") String period,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false, defaultValue = "Worker") String salaryCategory,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate startDate,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate endDate) {
        return ResponseEntity.ok(ApiResponse.success(
                dashboardService.getDivisionWorkAnalytics(period, divisionId, salaryCategory, startDate, endDate)));
    }


    @GetMapping("/shift-manpower-analytics")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<ShiftManpowerAnalyticsResponse>> getShiftManpowerAnalytics(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId) {
        return ResponseEntity.ok(ApiResponse.success(
                dashboardService.getShiftManpowerAnalytics(date, branchId, divisionId, departmentId)));
    }


    @GetMapping("/recruitment-alert")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<RecruitmentAlertResponse>> getRecruitmentAlertAnalytics(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId) {
        return ResponseEntity.ok(ApiResponse.success(
                dashboardService.getRecruitmentAlertAnalytics(date, branchId, divisionId)));
    }


    @GetMapping("/turnover-comparison")
    @PreAuthorize("hasAuthority('DASHBOARD:VIEW_ALL')")
    public ResponseEntity<ApiResponse<TurnoverComparisonResponse>> getTurnoverComparisonAnalytics(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId) {
        return ResponseEntity.ok(ApiResponse.success(
                dashboardService.getTurnoverComparisonAnalytics(month, branchId, divisionId)));
    }

}
