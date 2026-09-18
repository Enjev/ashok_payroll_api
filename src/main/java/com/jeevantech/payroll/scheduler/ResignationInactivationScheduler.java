package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.service.employee.EmployeeExitService;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Daily cron that inactivates employees whose approved resignation has a
 * last working day in the past but who are still marked ACTIVE.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "payroll.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ResignationInactivationScheduler {

    private final EmployeeExitService employeeExitService;
    private final JobRunService jobRunService;

    @Scheduled(cron = "${payroll.scheduling.resignation-inactivation-cron:0 0 1 * * *}")
    public void inactivateOverdueResignedEmployees() {
        LocalDate today = LocalDate.now();
        log.info("CRON: Scheduled resignation inactivation check started for {}", today);

        try {
            JobRun run = jobRunService.startJobRun("RESIGNATION_INACTIVATION", today.toString(), "CRON", "SYSTEM");
            int count = employeeExitService.inactivateOverdueResignedEmployees();
            jobRunService.finishJobRun(run.getId(), "COMPLETED", count, count, 0, 0,
                    count + " employee(s) inactivated");
            log.info("CRON: Resignation inactivation completed — {} employees inactivated", count);
        } catch (Exception e) {
            log.error("CRON: Failed resignation inactivation job: {}", e.getMessage(), e);
        }
    }
}
