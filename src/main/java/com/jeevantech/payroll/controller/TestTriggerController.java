package com.jeevantech.payroll.controller;

import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.system.JobRunService;
import com.jeevantech.payroll.entity.system.JobRun;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class TestTriggerController {

    private final AttendanceProcessingService attendanceProcessingService;
    private final JobRunService jobRunService;

    @PostMapping("/trigger-cron")
    @PreAuthorize("hasAuthority('ATTENDANCE:ADMIN')")
    public ResponseEntity<?> triggerCron(@RequestParam String dateStr) {
        LocalDate date = LocalDate.parse(dateStr);
        JobRun run = jobRunService.startJobRun("ATTENDANCE_DAILY", date.toString(), "MANUAL", "SYSTEM");
        attendanceProcessingService.processAllActiveEmployeesForDate(date, run.getId());
        return ResponseEntity.ok("Cron processed for " + dateStr);
    }
}
