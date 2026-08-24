package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.system.JobRunService;
import com.jeevantech.payroll.entity.system.JobRun;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Automated attendance & payroll scheduled jobs.
 * Enabled by default (or configured via {@code payroll.scheduling.enabled}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "payroll.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class PayrollJobsScheduler {

    private final AttendanceProcessingService attendanceProcessingService;
    private final MonthlyAttendanceConsolidationService monthlyAttendanceConsolidationService;
    private final JobRunService jobRunService;

    /**
     * Nightly Daily Attendance Processing:
     * Runs at 07:05 AM server time; processes previous calendar day for all active employees.
     * Automatically sets ABSENT for employees who did not punch, calculates OT, and flags anomalies.
     */
    @Scheduled(cron = "${payroll.scheduling.daily-attendance-cron:0 5 7 * * *}")
    public void nightlyDailyAttendance() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        log.info("CRON: Scheduled daily attendance processing started for {}", yesterday);
        
        try {
            JobRun run = jobRunService.startJobRun("ATTENDANCE_DAILY", yesterday.toString(), "CRON", "SYSTEM");
            attendanceProcessingService.processAllActiveEmployeesForDate(yesterday, run.getId());
        } catch (Exception e) {
            log.error("CRON: Failed to start scheduled daily attendance job: {}", e.getMessage());
        }
    }

    /**
     * Monthly Attendance Auto-Consolidation:
     * Runs on the 1st day of every month at 03:00 AM.
     * Automatically aggregates all daily summaries of the previous month into DRAFT monthly records.
     */
    @Scheduled(cron = "${payroll.scheduling.monthly-consolidation-cron:0 0 3 1 * *}")
    public void monthlyAttendanceConsolidation() {
        YearMonth lastMonth = YearMonth.now().minusMonths(1);
        log.info("CRON: Scheduled monthly attendance consolidation started for {}", lastMonth);

        try {
            JobRun run = jobRunService.startJobRun("ATTENDANCE_MONTHLY_CONSOLIDATION", lastMonth.toString(), "CRON", "SYSTEM");
            int count = monthlyAttendanceConsolidationService.consolidateAllActiveForMonth(lastMonth.getYear(), lastMonth.getMonthValue());
            jobRunService.finishJobRun(run.getId(), "COMPLETED", count, count, 0, 0, null);
            log.info("CRON: Successfully consolidated {} employees for {}", count, lastMonth);
        } catch (Exception e) {
            log.error("CRON: Failed monthly attendance consolidation: {}", e.getMessage());
        }
    }
}
