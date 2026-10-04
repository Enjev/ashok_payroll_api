package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.service.employee.PromotionService;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Daily cron that applies APPROVED promotions whose effective date has arrived.
 *
 * <p>Multi-instance safe twice over: the JobRun row for (PROMOTION_APPLY, today) is the cross-instance
 * lock, and {@link PromotionService#applyDueApprovedPromotions()} re-checks each promotion under a row
 * lock, so a promotion is never applied twice.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "payroll.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class PromotionApplyScheduler {

    private final PromotionService promotionService;
    private final JobRunService jobRunService;

    @Scheduled(cron = "${payroll.scheduling.promotion-apply-cron:0 15 0 * * *}")
    public void applyDuePromotions() {
        LocalDate today = LocalDate.now();
        log.info("CRON: Scheduled promotion apply started for {}", today);

        JobRun run;
        try {
            run = jobRunService.startJobRun("PROMOTION_APPLY", today.toString(), "CRON", "SYSTEM");
        } catch (Exception e) {
            // Most likely another instance already holds today's run.
            log.warn("CRON: promotion apply not started for {}: {}", today, e.getMessage());
            return;
        }

        try {
            int[] result = promotionService.applyDuePromotions();
            jobRunService.finishJobRun(run.getId(), result[1] == 0 ? "COMPLETED" : "FAILED",
                    result[0] + result[1], result[0], result[1], 0,
                    result[0] + " promotion(s) applied, " + result[1] + " failed");
            log.info("CRON: promotion apply completed — {} applied, {} failed", result[0], result[1]);
        } catch (Exception e) {
            log.error("CRON: promotion apply failed for {}: {}", today, e.getMessage(), e);
            jobRunService.finishJobRun(run.getId(), "FAILED", 0, 0, 0, 0, "Promotion apply failed");
        }
    }
}
