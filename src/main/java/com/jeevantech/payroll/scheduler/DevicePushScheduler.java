package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.service.attendance.push.DeviceMaintenanceService;
import com.jeevantech.payroll.service.attendance.push.DevicePunchProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Timers for the biometric push feed. Each job catches its own errors so one never stops another. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DevicePushScheduler {

    private final DevicePunchProcessor processor;
    private final DeviceMaintenanceService maintenance;

    /** Stored punches become attendance within seconds of arriving. */
    @Scheduled(fixedDelayString = "${biometric.push.processing-interval-ms:5000}", initialDelay = 20_000)
    public void processInbox() {
        try {
            int n = processor.processPending();
            if (n > 0) {
                log.debug("Push: looked at {} stored punches", n);
            }
        } catch (Exception e) {
            log.error("Push: processing pass failed: {}", e.getMessage(), e);
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void flagOffline() {
        try {
            maintenance.flagOfflineMachines();
            maintenance.expireStaleCommands();
        } catch (Exception e) {
            log.error("Push: offline check failed: {}", e.getMessage(), e);
        }
    }

    /** After midnight, when the day's traffic is over. */
    @Scheduled(cron = "${biometric.push.resync-cron:0 10 2 * * *}")
    public void nightlyResync() {
        try {
            int n = maintenance.queueNightlyResync();
            log.info("Push: nightly resend requested from {} machine(s)", n);
        } catch (Exception e) {
            log.error("Push: nightly resend failed: {}", e.getMessage(), e);
        }
    }

    @Scheduled(cron = "0 40 3 * * *")
    public void purgeHeartbeats() {
        try {
            maintenance.purgeOldHeartbeats();
        } catch (Exception e) {
            log.error("Push: heartbeat cleanup failed: {}", e.getMessage(), e);
        }
    }
}
