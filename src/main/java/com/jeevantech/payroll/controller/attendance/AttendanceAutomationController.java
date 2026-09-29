package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.system.JobRunService;
import com.jeevantech.payroll.service.system.RateLimitService;
import com.jeevantech.payroll.entity.system.JobRun;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/attendance")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Automation", description = "Batch daily processing and monthly consolidation")
public class AttendanceAutomationController {

    private final AttendanceProcessingService attendanceProcessingService;
    private final MonthlyAttendanceConsolidationService monthlyAttendanceConsolidationService;
    private final AttendanceService attendanceService;
    private final RateLimitService rateLimitService;
    private final JobRunService jobRunService;

    @PostMapping("/process/daily")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:UPDATE')")
    @Operation(summary = "Process daily attendance for all active employees")
    public ResponseEntity<ApiResponse<Map<String, Object>>> processDailyAll(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Principal principal) {
        rateLimitService.checkBatchTriggerRateLimit(principal.getName());
        
        JobRun run = jobRunService.startJobRun("ATTENDANCE_DAILY", date.toString(), "MANUAL", principal.getName());
        attendanceProcessingService.processAllActiveEmployeesForDate(date, run.getId());
        
        return ResponseEntity.accepted().body(ApiResponse.success("Background processing started", 
                Map.of("date", date.toString(), "runId", run.getId())));
    }

    @PostMapping("/process/daily/range")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:UPDATE')")
    @Operation(summary = "Process daily attendance for all active employees in a date range")
    public ResponseEntity<ApiResponse<Map<String, Object>>> processDailyRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Principal principal) {
        rateLimitService.checkBatchTriggerRateLimit(principal.getName());
        
        String period = startDate.toString() + "_to_" + endDate.toString();
        JobRun run = jobRunService.startJobRun("ATTENDANCE_RANGE", period, "MANUAL", principal.getName());
        attendanceProcessingService.processDateRange(startDate, endDate, run.getId());
        
        return ResponseEntity.ok(ApiResponse.success(
                Map.of("startDate", startDate.toString(), "endDate", endDate.toString(), "status", "started", "runId", run.getId())));
    }

    @PostMapping("/process/employee/{empNo}")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:UPDATE')")
    @Operation(summary = "Process daily attendance for one employee")
    public ResponseEntity<ApiResponse<Object>> processDailyOne(
            @PathVariable String empNo,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        var summary = attendanceService.refreshDailyAttendance(empNo, date);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    @PostMapping("/monthly/consolidate")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:CREATE')")
    @Operation(summary = "Consolidate monthly attendance for all active employees")
    public ResponseEntity<ApiResponse<Map<String, Object>>> consolidateMonthAll(
            @RequestParam int year,
            @RequestParam int month,
            Principal principal) {
        rateLimitService.checkBatchTriggerRateLimit(principal.getName());
        String period = String.format("%04d-%02d", year, month);
        JobRun run = jobRunService.startJobRun("ATTENDANCE_MONTHLY", period, "MANUAL", principal.getName());
        
        int n = 0;
        try {
            n = monthlyAttendanceConsolidationService.consolidateAllActiveForMonth(year, month);
            jobRunService.finishJobRun(run.getId(), "COMPLETED", n, n, 0, 0, null);
        } catch (Exception e) {
            jobRunService.finishJobRun(run.getId(), "FAILED", n, n, 0, 0, "Fatal error: " + e.getMessage());
            throw e;
        }
        
        return ResponseEntity.ok(ApiResponse.success(Map.of("year", year, "month", month, "employeesProcessed", n, "runId", run.getId())));
    }

    @PostMapping("/monthly/consolidate/employee/{empNo}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:CREATE')")
    @Operation(summary = "Consolidate monthly attendance for one employee")
    public ResponseEntity<ApiResponse<Map<String, Object>>> consolidateMonthOne(
            @PathVariable String empNo,
            @RequestParam int year,
            @RequestParam int month) {
        EmpAttendMonthlySummary m = monthlyAttendanceConsolidationService.consolidateForEmployee(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(toMonthlyMap(m)));
    }

    @GetMapping("/monthly-summary/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'MONTHLY_SUMMARY:VIEW_ALL')")
    @Operation(summary = "Get monthly attendance summary for an employee")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getMonthlySummary(
            @PathVariable String empNo,
            @RequestParam int year,
            @RequestParam int month) {
        EmpAttendMonthlySummary m = monthlyAttendanceConsolidationService.getMonthlySummary(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(toMonthlyMap(m)));
    }

    @PutMapping("/monthly-summary/{id}/finalize")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:UPDATE')")
    @Operation(summary = "Finalize a monthly attendance summary")
    public ResponseEntity<ApiResponse<Map<String, Object>>> finalizeMonthly(@PathVariable Long id) {
        EmpAttendMonthlySummary m = monthlyAttendanceConsolidationService.finalizeForEmployee(id, "SYSTEM_AUTOMATION");
        return ResponseEntity.ok(ApiResponse.success(toMonthlyMap(m)));
    }

    private static Map<String, Object> toMonthlyMap(EmpAttendMonthlySummary m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("monthlySummaryId", m.getMonthlySummaryId());
        map.put("empNo", m.getEmployee().getEmpNo());
        map.put("branchId", m.getBranch().getBranchId());
        map.put("year", m.getSummaryYear());
        map.put("month", m.getSummaryMonth());
        map.put("totalWorkingDays", m.getTotalWorkingDays());
        map.put("presentDays", m.getPresentDays());
        map.put("absentDays", m.getAbsentDays());
        map.put("leaveDays", m.getLeaveDays());
        map.put("holidayDays", m.getHolidayDays());
        map.put("weekOffDays", m.getWeekOffDays());
        map.put("onDutyDays", m.getOnDutyDays());
        map.put("halfDayCount", m.getHalfDayCount());
        map.put("totalWorkHours", m.getTotalWorkHours());
        map.put("lopDays", m.getLopDays());
        map.put("status", m.getStatus());
        return map;
    }
}
