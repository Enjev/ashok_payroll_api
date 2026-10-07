package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Runs a bulk monthly consolidation in the background and records the outcome on its job run.
 *
 * <p>Its own bean because {@code @Async} works through a Spring proxy; a method on the service
 * calling itself would run inline on the request thread.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MonthlyConsolidationRunner {

    private final MonthlyAttendanceConsolidationService consolidationService;
    private final JobRunService jobRunService;

    @Async("batchTaskExecutor")
    public void run(Long runId, int year, int month) {
        log.info("Bulk monthly consolidation #{} started for {}-{}", runId, year, month);
        try {
            var r = consolidationService.consolidateAllActiveForMonth(year, month, runId);
            String remarks = r.skipped() > 0 ? r.skipped() + " already finalized (skipped)" : null;
            jobRunService.finishJobRun(runId, "COMPLETED", r.total(), r.success(), r.failed(), r.skipped(), remarks);
        } catch (Exception e) {
            log.error("Bulk monthly consolidation #{} failed for {}-{}: {}", runId, year, month, e.getMessage(), e);
            jobRunService.finishJobRun(runId, "FAILED", 0, 0, 0, 0, "Error: " + e.getMessage());
        }
    }
}
