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
 *
 * Batch-trigger endpoints are rate limited to prevent accidental or malicious
 * concurrent full-company batch runs that exhaust the DB connection pool:
 * - Attendance daily / range processing: 1 trigger per minute per user
 * - Monthly consolidation: 1 trigger per minute per user
 * - Payroll automation: 1 trigger per minute per user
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

    // Rate limit: 1 batch trigger per minute per user — prevents concurrent full-company runs
    public static final int BATCH_TRIGGER_LIMIT = 1;
    public static final Duration BATCH_TRIGGER_REFILL_DURATION = Duration.ofMinutes(1);

    // Rate limit: 10 device auth / PIN attempts per 15 minutes per deviceId.
    // Prevents brute-forcing a 6-digit PIN (~1M combinations) — at this rate an
    // attacker can try at most ~960 guesses/day before being locked out each window.
    public static final int DEVICE_AUTH_LIMIT = 10;
    public static final Duration DEVICE_AUTH_REFILL_DURATION = Duration.ofMinutes(15);

    // Store buckets per IP address
    private final Map<String, Bucket> loginBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> registerBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> passwordResetBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> batchTriggerBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> deviceAuthBuckets = new ConcurrentHashMap<>();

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
     * Get or create a bucket for batch-trigger rate limiting (keyed by username or IP).
     */
    public Bucket getBatchTriggerBucket(String key) {
        return batchTriggerBuckets.computeIfAbsent(key, this::createBatchTriggerBucket);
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

    private Bucket createBatchTriggerBucket(String key) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(BATCH_TRIGGER_LIMIT)
                        .refillIntervally(BATCH_TRIGGER_LIMIT, BATCH_TRIGGER_REFILL_DURATION)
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

    public Bucket getDeviceAuthBucket(String deviceId) {
        return deviceAuthBuckets.computeIfAbsent(deviceId, this::createDeviceAuthBucket);
    }

    private Bucket createDeviceAuthBucket(String key) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(DEVICE_AUTH_LIMIT)
                        .refillIntervally(DEVICE_AUTH_LIMIT, DEVICE_AUTH_REFILL_DURATION)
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
        batchTriggerBuckets.clear();
        deviceAuthBuckets.clear();
    }
}

