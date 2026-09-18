package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpLeaveRequest;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import java.util.List;
import java.time.temporal.ChronoUnit;

/**
 * Batch and hook-driven attendance processing for all active employees.
 */
// ====================================================================================================
// CRITICAL NOTICE TO DEVELOPERS:
// The Attendance Engine batch processing is built properly, fully verified, and working fine as expected.
// Do NOT modify or refactor existing batch/daily logic unless there is an approved new requirement.
// Before making ANY changes to this engine, you MUST check with and get approval from:
// SDE-1 Developer: Ebi Samuel (ebi.dev26@gmail.com and ebi@jeevantech.in)
// ====================================================================================================
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceProcessingService {

    private final EmpMasterRepository empMasterRepository;
    private final AttendanceService attendanceService;
    private final ApplicationContext applicationContext;
    private final JobRunService jobRunService;

    // Lazy to avoid a circular dependency chain: MonthlyAttendanceConsolidationService
    // → EmpMasterRepository ← AttendanceProcessingService.
    @Lazy
    private final MonthlyAttendanceConsolidationService consolidationService;

    /**
     * @return number of employees successfully processed
     */
    @Async("batchTaskExecutor")
    public void processAllActiveEmployeesForDate(LocalDate date, Long runId) {
        int ok = 0;
        int failed = 0;
        
        log.info("Starting daily attendance batch for {} (Run ID: {})", date, runId);

        // F1: Break the self-invocation bug by fetching the proxied bean
        AttendanceProcessingService proxy = applicationContext.getBean(AttendanceProcessingService.class);

        List<String> empNos = empMasterRepository.findEmpNosByStatus("ACTIVE");
        int total = empNos != null ? empNos.size() : 0;

        if (runId != null) {
            jobRunService.updateJobProgress(runId, total, 0, 0);
        }

        try {
            if (empNos != null) {
                for (int i = 0; i < total; i++) {
                    String empNo = empNos.get(i);
                    if (proxy.processEmployeeDateQuiet(empNo, date)) {
                        ok++;
                    } else {
                        failed++;
                    }

                    // Report progress periodically (every 10 employees, or on completion)
                    if (runId != null && ((i + 1) % 10 == 0 || (i + 1) == total)) {
                        jobRunService.updateJobProgress(runId, total, ok, failed);
                    }
                }
            }

            log.info("Daily attendance batch for {}: {} employees processed successfully, {} failed", date, ok, failed);
            if (runId != null) {
                jobRunService.finishJobRun(runId, "COMPLETED", total, ok, failed, 0, null);
            }

            // End-of-month guard: if the date we just processed was the LAST day of its month, the
            // monthly consolidation cron (3:00 AM on the 1st) will have already run before this daily
            // batch (8:30 AM on the 1st). That means yesterday's attendance data — the most critical
            // day — was NOT included in the frozen monthly summary. Re-consolidate now that the batch
            // has completed so the monthly row reflects the full, correct month.
            if (date.equals(date.withDayOfMonth(date.lengthOfMonth()))) {
                log.info("Daily batch processed last day of month ({}); triggering monthly re-consolidation for {}-{}",
                         date, date.getYear(), date.getMonthValue());
                try {
                    int consolidated = consolidationService.consolidateAllActiveForMonth(
                            date.getYear(), date.getMonthValue());
                    log.info("End-of-month re-consolidation completed: {} employee(s) for {}-{}",
                             consolidated, date.getYear(), date.getMonthValue());
                } catch (Exception ex) {
                    log.error("End-of-month re-consolidation failed for {}-{}: {}",
                              date.getYear(), date.getMonthValue(), ex.getMessage(), ex);
                }
            }
        } catch (Exception e) {
            log.error("Fatal error in daily attendance batch for {}", date, e);
            if (runId != null) {
                jobRunService.finishJobRun(runId, "FAILED", total, ok, failed, 0, "Fatal error: " + e.getMessage());
            }
        }
    }

    @Async("batchTaskExecutor")
    public void processDateRange(LocalDate startDate, LocalDate endDate, Long runId) {
        LocalDate d = startDate;
        int totalOk = 0;
        int totalFailed = 0;
        List<String> empNos = empMasterRepository.findEmpNosByStatus("ACTIVE");
        int empCount = empNos != null ? empNos.size() : 0;
        long numDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        int totalUnits = (int) (empCount * numDays);
        int processedUnits = 0;

        if (runId != null) {
            jobRunService.updateJobProgress(runId, totalUnits, 0, 0);
        }

        try {
            AttendanceProcessingService proxy = applicationContext.getBean(AttendanceProcessingService.class);
            while (!d.isAfter(endDate)) {
                if (empNos != null) {
                    for (String empNo : empNos) {
                        if (proxy.processEmployeeDateQuiet(empNo, d)) {
                            totalOk++;
                        } else {
                            totalFailed++;
                        }
                        processedUnits++;
                        if (runId != null && (processedUnits % 25 == 0 || processedUnits == totalUnits)) {
                            jobRunService.updateJobProgress(runId, totalUnits, totalOk, totalFailed);
                        }
                    }
                }
                d = d.plusDays(1);
            }
            if (runId != null) {
                jobRunService.finishJobRun(runId, "COMPLETED", totalUnits, totalOk, totalFailed, 0, null);
            }
        } catch (Exception e) {
            log.error("Fatal error in attendance range batch", e);
            if (runId != null) {
                jobRunService.finishJobRun(runId, "FAILED", totalUnits, totalOk, totalFailed, 0, "Fatal error: " + e.getMessage());
            }
        }
    }

    public boolean processEmployeeDateQuiet(String empNo, LocalDate date) {
        try {
            attendanceService.refreshDailyAttendance(empNo, date);
            return true;
        } catch (Exception ex) {
            log.debug("Skip attendance for {} on {}: {}", empNo, date, ex.getMessage());
            return false;
        }
    }

    public void syncApprovedLeaveToAttendance(EmpLeaveRequest leaveRequest) {
        String empNo = leaveRequest.getEmployee().getEmpNo();
        LocalDate d = leaveRequest.getFromDate();
        while (!d.isAfter(leaveRequest.getToDate())) {
            processEmployeeDateQuiet(empNo, d);
            d = d.plusDays(1);
        }
    }
}
