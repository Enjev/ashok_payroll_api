package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.config.RateLimitConfig;
import com.jeevantech.payroll.exception.RateLimitExceededException;
import io.github.bucket4j.Bucket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Service for checking and enforcing rate limits.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RateLimitService {

    private final RateLimitConfig rateLimitConfig;

    /**
     * Check login rate limit for an IP address.
     * @throws RateLimitExceededException if rate limit is exceeded
     */
    public void checkLoginRateLimit(String ipAddress) {
        Bucket bucket = rateLimitConfig.getLoginBucket(ipAddress);
        if (!bucket.tryConsume(1)) {
            log.warn("Login rate limit exceeded for IP: {}", ipAddress);
            throw new RateLimitExceededException(
                    "Too many login attempts. Please try again in 1 minute.",
                    RateLimitConfig.LOGIN_REFILL_DURATION.toSeconds()
            );
        }
    }

    /**
     * Check registration rate limit for an IP address.
     * @throws RateLimitExceededException if rate limit is exceeded
     */
    public void checkRegisterRateLimit(String ipAddress) {
        Bucket bucket = rateLimitConfig.getRegisterBucket(ipAddress);
        if (!bucket.tryConsume(1)) {
            log.warn("Registration rate limit exceeded for IP: {}", ipAddress);
            throw new RateLimitExceededException(
                    "Too many registration attempts. Please try again in 1 minute.",
                    RateLimitConfig.REGISTER_REFILL_DURATION.toSeconds()
            );
        }
    }

    /**
     * Check password reset rate limit for an IP address.
     * @throws RateLimitExceededException if rate limit is exceeded
     */
    public void checkPasswordResetRateLimit(String ipAddress) {
        Bucket bucket = rateLimitConfig.getPasswordResetBucket(ipAddress);
        if (!bucket.tryConsume(1)) {
            log.warn("Password reset rate limit exceeded for IP: {}", ipAddress);
            throw new RateLimitExceededException(
                    "Too many password reset attempts. Please try again in 1 minute.",
                    RateLimitConfig.PASSWORD_RESET_REFILL_DURATION.toSeconds()
            );
        }
    }

    /**
     * Get remaining login attempts for an IP address.
     */
    public long getRemainingLoginAttempts(String ipAddress) {
        return rateLimitConfig.getLoginBucket(ipAddress).getAvailableTokens();
    }
}

