package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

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

    @PostMapping("/process/daily")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    @Operation(summary = "Process daily attendance for all active employees")
    public ResponseEntity<ApiResponse<Map<String, Object>>> processDailyAll(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        attendanceProcessingService.processAllActiveEmployeesForDate(date);
        return ResponseEntity.accepted().body(ApiResponse.success("Background processing started", Map.of("date", date.toString())));
    }

    @PostMapping("/process/daily/range")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    @Operation(summary = "Process daily attendance for all active employees in a date range")
    public ResponseEntity<ApiResponse<Map<String, Object>>> processDailyRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        attendanceProcessingService.processDateRange(startDate, endDate);
        return ResponseEntity.ok(ApiResponse.success(
                Map.of("startDate", startDate.toString(), "endDate", endDate.toString(), "status", "completed")));
    }

    @PostMapping("/process/employee/{empNo}")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    @Operation(summary = "Process daily attendance for one employee")
    public ResponseEntity<ApiResponse<Object>> processDailyOne(
            @PathVariable String empNo,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        var summary = attendanceService.refreshDailyAttendance(empNo, date);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    @PostMapping("/monthly/consolidate")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    @Operation(summary = "Consolidate monthly attendance for all active employees")
    public ResponseEntity<ApiResponse<Map<String, Object>>> consolidateMonthAll(
            @RequestParam int year,
            @RequestParam int month) {
        int n = monthlyAttendanceConsolidationService.consolidateAllActiveForMonth(year, month);
        return ResponseEntity.ok(ApiResponse.success(Map.of("year", year, "month", month, "employeesProcessed", n)));
    }

    @PostMapping("/monthly/consolidate/employee/{empNo}")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    @Operation(summary = "Consolidate monthly attendance for one employee")
    public ResponseEntity<ApiResponse<Map<String, Object>>> consolidateMonthOne(
            @PathVariable String empNo,
            @RequestParam int year,
            @RequestParam int month) {
        EmpAttendMonthlySummary m = monthlyAttendanceConsolidationService.consolidateForEmployee(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(toMonthlyMap(m)));
    }

    @GetMapping("/monthly-summary/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Get monthly attendance summary for an employee")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getMonthlySummary(
            @PathVariable String empNo,
            @RequestParam int year,
            @RequestParam int month) {
        EmpAttendMonthlySummary m = monthlyAttendanceConsolidationService.getMonthlySummary(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(toMonthlyMap(m)));
    }

    @PutMapping("/monthly-summary/{id}/finalize")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    @Operation(summary = "Finalize a monthly attendance summary")
    public ResponseEntity<ApiResponse<Map<String, Object>>> finalizeMonthly(@PathVariable Long id) {
        EmpAttendMonthlySummary m = monthlyAttendanceConsolidationService.finalizeMonthlySummary(id);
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
