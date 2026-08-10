package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.system.JobRunService;
import com.jeevantech.payroll.entity.system.JobRun;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Optional scheduled jobs. Enable with {@code payroll.scheduling.enabled=true}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "payroll.scheduling.enabled", havingValue = "true")
public class PayrollJobsScheduler {

    private final AttendanceProcessingService attendanceProcessingService;
    private final JobRunService jobRunService;

    /** Default 02:00 server time; process previous calendar day for all active employees. */
    @Scheduled(cron = "${payroll.scheduling.daily-attendance-cron:0 0 2 * * *}")
    public void nightlyDailyAttendance() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        log.info("Scheduled daily attendance processing for {}", yesterday);
        
        try {
            JobRun run = jobRunService.startJobRun("ATTENDANCE_DAILY", yesterday.toString(), "CRON", "SYSTEM");
            attendanceProcessingService.processAllActiveEmployeesForDate(yesterday, run.getId());
        } catch (Exception e) {
            log.error("Failed to start scheduled attendance job: {}", e.getMessage());
        }
    }
}
