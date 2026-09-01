package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.dto.response.tams.ShiftRotationRunResponse;
import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.ShiftRotationService;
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
    private final ShiftRotationService shiftRotationService;
    private final JobRunService jobRunService;

    /**
     * Nightly Daily Attendance Processing:
     * Runs at 08:30 AM server time; processes previous calendar day for all active employees.
     * Automatically sets ABSENT for employees who did not punch, calculates OT, and flags anomalies.
     */
    @Scheduled(cron = "${payroll.scheduling.daily-attendance-cron:0 30 8 * * *}")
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
     * Shift Rotation:
     * Runs every day at 00:30 and does nothing unless today is the weekday configured on the
     * rotational shifts. A data-driven weekday cannot be expressed as a cron expression, and a
     * daily tick means changing the rotation day from Monday to Wednesday is a form edit rather
     * than a redeploy.
     *
     * <p>Deliberately before the day's first punch: the roster row an employee's attendance is
     * resolved against has to already say the new shift.
     */
    @Scheduled(cron = "${payroll.scheduling.shift-rotation-cron:0 30 0 * * *}")
    public void dailyShiftRotation() {
        LocalDate today = LocalDate.now();

        try {
            // Cheap check first so a non-rotation day doesn't leave a JobRun row every night.
            var status = shiftRotationService.getStatus();
            if (!Boolean.TRUE.equals(status.getValid())) {
                log.debug("CRON: shift rotation skipped for {} — {}", today, status.getMessage());
                return;
            }
            if (!today.getDayOfWeek().name().equals(status.getRotationWeekday())) {
                log.debug("CRON: shift rotation skipped — {} is not the rotation day ({})",
                        today.getDayOfWeek(), status.getRotationWeekday());
                return;
            }

            log.info("CRON: shift rotation started for {}", today);
            JobRun run = jobRunService.startJobRun("SHIFT_ROTATION", today.toString(), "CRON", "SYSTEM");
            ShiftRotationRunResponse result =
                    shiftRotationService.runRotation(today, false, false, "SYSTEM");
            int total = result.getMovedCount() + result.getSkippedCount();
            jobRunService.finishJobRun(run.getId(), "COMPLETED", total,
                    result.getMovedCount(), 0, result.getSkippedCount(), result.getMessage());
            log.info("CRON: {}", result.getMessage());
        } catch (Exception e) {
            log.error("CRON: shift rotation failed for {}: {}", today, e.getMessage(), e);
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
