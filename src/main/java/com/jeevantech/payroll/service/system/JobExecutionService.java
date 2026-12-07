package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.audit.ActorContext;
import com.jeevantech.payroll.dto.system.JobRunRequestDTO;
import com.jeevantech.payroll.dto.system.JobRunResponseDTO;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.PasswordResetTokenRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.employee.EmployeeExitService;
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
    private final AttendanceService attendanceService;
    private final EmpMasterRepository empMasterRepository;
    private final EmployeeExitService employeeExitService;

    /**
     * Trigger a job asynchronously based on the request configuration.
     */
    public JobRunResponseDTO triggerJob(JobRunRequestDTO request, String username) {
        String jobType = request.getJobType().toUpperCase();
        String empNo = (request.getEmpNo() != null && !request.getEmpNo().trim().isEmpty())
                ? request.getEmpNo().trim()
                : null;

        if (empNo != null && !empMasterRepository.existsById(empNo)) {
            throw new ResourceNotFoundException("Employee", "empNo", empNo);
        }

        switch (jobType) {
            case "ATTENDANCE_DAILY":
                return (empNo != null)
                        ? triggerDailyAttendanceForEmployee(request.getTargetDate(), empNo, username)
                        : triggerDailyAttendance(request.getTargetDate(), username);

            case "ATTENDANCE_RANGE":
                return (empNo != null)
                        ? triggerRangeAttendanceForEmployee(request.getStartDate(), request.getEndDate(), empNo, username)
                        : triggerRangeAttendance(request.getStartDate(), request.getEndDate(), username);

            case "ATTENDANCE_MONTHLY_CONSOLIDATION":
            case "ATTENDANCE_MONTHLY":
                return (empNo != null)
                        ? triggerMonthlyConsolidationForEmployee(request.getYear(), request.getMonth(), empNo, username)
                        : triggerMonthlyConsolidation(request.getYear(), request.getMonth(), username);

            case "TOKEN_CLEANUP":
                return triggerTokenCleanup(username);

            case "RESIGNATION_INACTIVATION":
                return triggerResignationInactivation(username);

            default:
                throw new com.jeevantech.payroll.exception.ValidationException("Unsupported job type: " + request.getJobType());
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

    private JobRunResponseDTO triggerDailyAttendanceForEmployee(LocalDate targetDate, String empNo, String username) {
        LocalDate date = (targetDate != null) ? targetDate : LocalDate.now().minusDays(1);
        String period = date.toString();

        JobRun run = jobRunService.startJobRun("ATTENDANCE_DAILY", period, "MANUAL", username);

        CompletableFuture.runAsync(ActorContext.wrap(() -> {
            try {
                attendanceService.refreshDailyAttendance(empNo, date);
                jobRunService.finishJobRun(run.getId(), "COMPLETED", 1, 1, 0, 0,
                        "Single employee run for empNo: " + empNo);
                log.info("Single employee daily attendance finished for emp={} on {}", empNo, date);
            } catch (Exception e) {
                log.error("Single employee daily attendance failed for emp={} on {}: {}", empNo, date, e.getMessage(), e);
                jobRunService.finishJobRun(run.getId(), "FAILED", 1, 0, 1, 0,
                        "Error for employee " + empNo + ": " + e.getMessage());
            }
        }));

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerRangeAttendance(LocalDate startDate, LocalDate endDate, String username) {
        if (startDate == null || endDate == null) {
            throw new com.jeevantech.payroll.exception.ValidationException("Both start date and end date are required for range processing");
        }
        if (startDate.isAfter(endDate)) {
            throw new com.jeevantech.payroll.exception.ValidationException("Start date cannot be after end date");
        }

        // Not truncated: cutting the label to 20 characters made different ranges starting on the
        // same day share one label, and so block each other through the job lock.
        String period = startDate + ".." + endDate;
        JobRun run = jobRunService.startJobRun("ATTENDANCE_RANGE", period, "MANUAL", username);

        attendanceProcessingService.processDateRange(startDate, endDate, run.getId());

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerRangeAttendanceForEmployee(LocalDate startDate, LocalDate endDate, String empNo, String username) {
        if (startDate == null || endDate == null) {
            throw new com.jeevantech.payroll.exception.ValidationException("Both start date and end date are required for range processing");
        }
        if (startDate.isAfter(endDate)) {
            throw new com.jeevantech.payroll.exception.ValidationException("Start date cannot be after end date");
        }

        // The employee is part of the label: the lock is on (job_type, period), and without it two
        // single-employee runs over the same dates would block each other.
        String period = startDate + ".." + endDate + ":" + empNo;
        JobRun run = jobRunService.startJobRun("ATTENDANCE_RANGE", period, "MANUAL", username);

        CompletableFuture.runAsync(ActorContext.wrap(() -> {
            int total = 0;
            int ok = 0;
            int failed = 0;
            LocalDate d = startDate;
            StringBuilder errLog = new StringBuilder();

            while (!d.isAfter(endDate)) {
                total++;
                try {
                    attendanceService.refreshDailyAttendance(empNo, d);
                    ok++;
                } catch (Exception ex) {
                    failed++;
                    log.warn("Attendance refresh failed for emp={} on {}: {}", empNo, d, ex.getMessage());
                    if (errLog.length() < 1000) {
                        errLog.append(d).append(": ").append(ex.getMessage()).append("\n");
                    }
                }
                d = d.plusDays(1);
            }

            String status = (failed == 0) ? "COMPLETED" : (ok > 0 ? "COMPLETED" : "FAILED");
            String remarks = "Single employee range run for empNo: " + empNo + " (" + ok + "/" + total + " days ok)";
            if (errLog.length() > 0) {
                remarks += "\nErrors:\n" + errLog;
            }
            jobRunService.finishJobRun(run.getId(), status, total, ok, failed, 0, remarks);
            log.info("Finished range attendance for emp={}: {} total, {} ok, {} failed", empNo, total, ok, failed);
        }));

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
        CompletableFuture.runAsync(ActorContext.wrap(() -> {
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
        }));

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerMonthlyConsolidationForEmployee(Integer year, Integer month, String empNo, String username) {
        YearMonth targetMonth;
        if (year != null && month != null) {
            targetMonth = YearMonth.of(year, month);
        } else {
            targetMonth = YearMonth.now().minusMonths(1);
        }

        String period = targetMonth.toString();
        JobRun run = jobRunService.startJobRun("ATTENDANCE_MONTHLY_CONSOLIDATION", period, "MANUAL", username);

        CompletableFuture.runAsync(ActorContext.wrap(() -> {
            try {
                monthlyAttendanceConsolidationService.consolidateForEmployee(
                        empNo, targetMonth.getYear(), targetMonth.getMonthValue()
                );
                jobRunService.finishJobRun(run.getId(), "COMPLETED", 1, 1, 0, 0,
                        "Single employee monthly consolidation for empNo: " + empNo);
                log.info("Single employee monthly consolidation finished for emp={} for {}", empNo, targetMonth);
            } catch (Exception e) {
                log.error("Single employee monthly consolidation failed for emp={} for {}: {}", empNo, targetMonth, e.getMessage(), e);
                jobRunService.finishJobRun(run.getId(), "FAILED", 1, 0, 1, 0,
                        "Error for employee " + empNo + ": " + e.getMessage());
            }
        }));

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerTokenCleanup(String username) {
        String period = LocalDate.now().toString();
        JobRun run = jobRunService.startJobRun("TOKEN_CLEANUP", period, "MANUAL", username);

        CompletableFuture.runAsync(ActorContext.wrap(() -> {
            try {
                passwordResetTokenRepository.deleteExpiredTokens(LocalDateTime.now());
                jobRunService.finishJobRun(run.getId(), "COMPLETED", 0, 0, 0, 0, "Expired tokens cleaned up successfully");
            } catch (Exception e) {
                jobRunService.finishJobRun(run.getId(), "FAILED", 0, 0, 0, 0, "Token cleanup error: " + e.getMessage());
            }
        }));

        return jobRunService.toResponseDTO(run);
    }

    private JobRunResponseDTO triggerResignationInactivation(String username) {
        String period = LocalDate.now().toString();
        JobRun run = jobRunService.startJobRun("RESIGNATION_INACTIVATION", period, "MANUAL", username);

        CompletableFuture.runAsync(ActorContext.wrap(() -> {
            try {
                int count = employeeExitService.inactivateOverdueResignedEmployees();
                jobRunService.finishJobRun(run.getId(), "COMPLETED", count, count, 0, 0,
                        count + " employee(s) inactivated");
                log.info("Manual resignation inactivation finished: {} employees inactivated", count);
            } catch (Exception e) {
                log.error("Manual resignation inactivation failed: {}", e.getMessage(), e);
                jobRunService.finishJobRun(run.getId(), "FAILED", 0, 0, 0, 0, "Error: " + e.getMessage());
            }
        }));

        return jobRunService.toResponseDTO(run);
    }
}
