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

/**
 * Batch and hook-driven attendance processing for all active employees.
 */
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
        int page = 0;
        int size = 200;
        Page<EmpMaster> empPage;
        
        log.info("Starting daily attendance batch for {} (Run ID: {})", date, runId);

        // F1: Break the self-invocation bug by fetching the proxied bean
        AttendanceProcessingService proxy = applicationContext.getBean(AttendanceProcessingService.class);

        try {
            do {
                // F12: Chunking — fetch active employees in batches of 200 to prevent OOM
                empPage = empMasterRepository.findByStatus("ACTIVE", PageRequest.of(page, size));
                for (EmpMaster employee : empPage.getContent()) {
                    if (proxy.processEmployeeDateQuiet(employee.getEmpNo(), date)) {
                        ok++;
                    } else {
                        failed++;
                    }
                }
                page++;
            } while (empPage.hasNext());

            log.info("Daily attendance batch for {}: {} employees processed successfully, {} failed", date, ok, failed);
            if (runId != null) {
                jobRunService.finishJobRun(runId, "COMPLETED", ok + failed, ok, failed, 0, null);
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
                jobRunService.finishJobRun(runId, "FAILED", ok + failed, ok, failed, 0, "Fatal error: " + e.getMessage());
            }
        }
    }

    @Async("batchTaskExecutor")
    public void processDateRange(LocalDate startDate, LocalDate endDate, Long runId) {
        LocalDate d = startDate;
        int totalOk = 0;
        int totalFailed = 0;
        
        try {
            while (!d.isAfter(endDate)) {
                // Sync process within the async task, don't spawn N async tasks
                int ok = 0;
                int failed = 0;
                int page = 0;
                int size = 200;
                Page<EmpMaster> empPage;
                AttendanceProcessingService proxy = applicationContext.getBean(AttendanceProcessingService.class);
                
                do {
                    empPage = empMasterRepository.findByStatus("ACTIVE", PageRequest.of(page, size));
                    for (EmpMaster employee : empPage.getContent()) {
                        if (proxy.processEmployeeDateQuiet(employee.getEmpNo(), d)) {
                            ok++;
                        } else {
                            failed++;
                        }
                    }
                    page++;
                } while (empPage.hasNext());
                
                totalOk += ok;
                totalFailed += failed;
                d = d.plusDays(1);
            }
            if (runId != null) {
                jobRunService.finishJobRun(runId, "COMPLETED", totalOk + totalFailed, totalOk, totalFailed, 0, null);
            }
        } catch (Exception e) {
            log.error("Fatal error in attendance range batch", e);
            if (runId != null) {
                jobRunService.finishJobRun(runId, "FAILED", totalOk + totalFailed, totalOk, totalFailed, 0, "Fatal error: " + e.getMessage());
            }
        }
    }

    @Transactional
    public boolean processEmployeeDateQuiet(String empNo, LocalDate date) {
        try {
            attendanceService.refreshDailyAttendance(empNo, date);
            return true;
        } catch (Exception ex) {
            log.debug("Skip attendance for {} on {}: {}", empNo, date, ex.getMessage());
            return false;
        }
    }

    @Transactional
    public void syncApprovedLeaveToAttendance(EmpLeaveRequest leaveRequest) {
        String empNo = leaveRequest.getEmployee().getEmpNo();
        LocalDate d = leaveRequest.getFromDate();
        while (!d.isAfter(leaveRequest.getToDate())) {
            processEmployeeDateQuiet(empNo, d);
            d = d.plusDays(1);
        }
    }
}
