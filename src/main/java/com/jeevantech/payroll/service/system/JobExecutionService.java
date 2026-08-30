package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.dto.system.JobRunRequestDTO;
import com.jeevantech.payroll.dto.system.JobRunResponseDTO;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.repository.auth.PasswordResetTokenRepository;
import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobExecutionService {

    private final JobRunService jobRunService;
    private final AttendanceProcessingService attendanceProcessingService;
    private final MonthlyAttendanceConsolidationService monthlyAttendanceConsolidationService;
    private final PasswordResetTokenRepository passwordResetTokenRepository;

    /**
     * Trigger a job asynchronously based on the request configuration.
     */
    public JobRunResponseDTO triggerJob(JobRunRequestDTO request, String username) {
        String jobType = request.getJobType().toUpperCase();

        switch (jobType) {
            case "ATTENDANCE_DAILY":
                return triggerDailyAttendance(request.getTargetDate(), username);

            case "ATTENDANCE_RANGE":
                return triggerRangeAttendance(request.getStartDate(), request.getEndDate(), username);

            case "ATTENDANCE_MONTHLY_CONSOLIDATION":
            case "ATTENDANCE_MONTHLY":
                return triggerMonthlyConsolidation(request.getYear(), request.getMonth(), username);

            case "TOKEN_CLEANUP":
                return triggerTokenCleanup(username);

            default:
                throw new IllegalArgumentException("Unsupported job type: " + request.getJobType());
        }
    }

    private JobRunResponseDTO triggerDailyAttendance(LocalDate targetDate, String username) {
        LocalDate date = (targetDate != null) ? targetDate : LocalDate.now().minusDays(1);
        String period = date.toString();

        JobRun run = jobRunService.startJobRun("ATTENDANCE_DAILY", period, "MANUAL", username);
        
        // Asynchronously process all active employees
        attendanceProcessingService.processAllActiveEmployeesForDate(date, run.getId());

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerRangeAttendance(LocalDate startDate, LocalDate endDate, String username) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Both start date and end date are required for range processing");
        }
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("Start date cannot be after end date");
        }

        String period = startDate.toString() + "_to_" + endDate.toString();
        JobRun run = jobRunService.startJobRun("ATTENDANCE_RANGE", period, "MANUAL", username);

        attendanceProcessingService.processDateRange(startDate, endDate, run.getId());

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerMonthlyConsolidation(Integer year, Integer month, String username) {
        YearMonth targetMonth;
        if (year != null && month != null) {
            targetMonth = YearMonth.of(year, month);
        } else {
            targetMonth = YearMonth.now().minusMonths(1);
        }

        String period = targetMonth.toString();
        JobRun run = jobRunService.startJobRun("ATTENDANCE_MONTHLY_CONSOLIDATION", period, "MANUAL", username);

        // Run monthly consolidation
        CompletableFuture.runAsync(() -> {
            try {
                int count = monthlyAttendanceConsolidationService.consolidateAllActiveForMonth(
                        targetMonth.getYear(), targetMonth.getMonthValue()
                );
                jobRunService.finishJobRun(run.getId(), "COMPLETED", count, count, 0, 0, null);
                log.info("Manual monthly consolidation finished: {} employees for {}", count, targetMonth);
            } catch (Exception e) {
                log.error("Manual monthly consolidation failed for {}: {}", targetMonth, e.getMessage(), e);
                jobRunService.finishJobRun(run.getId(), "FAILED", 0, 0, 0, 0, "Error: " + e.getMessage());
            }
        });

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerTokenCleanup(String username) {
        String period = LocalDate.now().toString();
        JobRun run = jobRunService.startJobRun("TOKEN_CLEANUP", period, "MANUAL", username);

        CompletableFuture.runAsync(() -> {
            try {
                passwordResetTokenRepository.deleteExpiredTokens(LocalDateTime.now());
                jobRunService.finishJobRun(run.getId(), "COMPLETED", 0, 0, 0, 0, "Expired tokens cleaned up successfully");
            } catch (Exception e) {
                jobRunService.finishJobRun(run.getId(), "FAILED", 0, 0, 0, 0, "Token cleanup error: " + e.getMessage());
            }
        });

        return jobRunService.toResponseDTO(run);
    }
}
