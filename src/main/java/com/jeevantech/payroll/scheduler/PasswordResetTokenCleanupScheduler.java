






package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.repository.auth.PasswordResetTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Scheduled job that purges expired password reset tokens from the database.
 *
 * <p>Without this cleanup, the {@code password_reset_tokens} table would grow
 * indefinitely with stale, expired rows. The job runs every night at 02:00
 * (server local time) and delegates to the repository's bulk-delete query.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordResetTokenCleanupScheduler {

    private final PasswordResetTokenRepository passwordResetTokenRepository;

    /**
     * Deletes all {@code password_reset_tokens} rows whose {@code expires_at}
     * timestamp is in the past.  Runs daily at 02:00 AM.
     */
    @Transactional
    @Scheduled(cron = "0 0 2 * * *")
    public void cleanUpExpiredTokens() {
        log.info("[PasswordResetTokenCleanup] Starting expired token cleanup at {}", LocalDateTime.now());
        try {
            passwordResetTokenRepository.deleteExpiredTokens(LocalDateTime.now());
            log.info("[PasswordResetTokenCleanup] Expired password reset tokens deleted successfully.");
        } catch (Exception e) {
            log.error("[PasswordResetTokenCleanup] Failed to clean up expired tokens: {}", e.getMessage(), e);
        }
    }
}
