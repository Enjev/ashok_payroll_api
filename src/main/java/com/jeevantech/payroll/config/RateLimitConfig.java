package com.jeevantech.payroll.config;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rate limiting configuration using Bucket4j.
 * 
 * Auth endpoints are rate limited to prevent brute force attacks:
 * - Login: 5 attempts per minute per IP
 * - Register: 3 attempts per minute per IP
 * - Password reset: 3 attempts per minute per IP
 */
@Configuration
public class RateLimitConfig {

    // Rate limit: 5 login attempts per minute per IP
    public static final int LOGIN_LIMIT = 5;
    public static final Duration LOGIN_REFILL_DURATION = Duration.ofMinutes(1);

    // Rate limit: 3 register attempts per minute per IP
    public static final int REGISTER_LIMIT = 3;
    public static final Duration REGISTER_REFILL_DURATION = Duration.ofMinutes(1);

    // Rate limit: 3 password reset attempts per minute per IP
    public static final int PASSWORD_RESET_LIMIT = 3;
    public static final Duration PASSWORD_RESET_REFILL_DURATION = Duration.ofMinutes(1);

    // Store buckets per IP address
    private final Map<String, Bucket> loginBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> registerBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> passwordResetBuckets = new ConcurrentHashMap<>();

    /**
     * Get or create a bucket for login rate limiting.
     */
    public Bucket getLoginBucket(String ipAddress) {
        return loginBuckets.computeIfAbsent(ipAddress, this::createLoginBucket);
    }

    /**
     * Get or create a bucket for registration rate limiting.
     */
    public Bucket getRegisterBucket(String ipAddress) {
        return registerBuckets.computeIfAbsent(ipAddress, this::createRegisterBucket);
    }

    /**
     * Get or create a bucket for password reset rate limiting.
     */
    public Bucket getPasswordResetBucket(String ipAddress) {
        return passwordResetBuckets.computeIfAbsent(ipAddress, this::createPasswordResetBucket);
    }

    private Bucket createLoginBucket(String key) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(LOGIN_LIMIT)
                        .refillIntervally(LOGIN_LIMIT, LOGIN_REFILL_DURATION)
                        .build())
                .build();
    }

    private Bucket createRegisterBucket(String key) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(REGISTER_LIMIT)
                        .refillIntervally(REGISTER_LIMIT, REGISTER_REFILL_DURATION)
                        .build())
                .build();
    }

    private Bucket createPasswordResetBucket(String key) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(PASSWORD_RESET_LIMIT)
                        .refillIntervally(PASSWORD_RESET_LIMIT, PASSWORD_RESET_REFILL_DURATION)
                        .build())
                .build();
    }

    /**
     * Clear all rate limit buckets (for testing or admin reset).
     */
    public void clearAllBuckets() {
        loginBuckets.clear();
        registerBuckets.clear();
        passwordResetBuckets.clear();
    }
}

