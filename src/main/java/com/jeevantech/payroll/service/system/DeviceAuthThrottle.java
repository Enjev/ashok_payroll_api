package com.jeevantech.payroll.service.system;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jeevantech.payroll.config.RateLimitConfig;
import com.jeevantech.payroll.exception.RateLimitExceededException;
import org.springframework.stereotype.Component;

/**
 * Failed-attempt lockout for kiosk device login and PIN validation.
 *
 * <p>{@link RateLimitConfig#DEVICE_AUTH_MAX_FAILURES} failures for one (device, client IP) key lock
 * that key for {@link RateLimitConfig#DEVICE_AUTH_LOCKOUT}. Only failures count; a successful login
 * clears the key and never consumes anything, so a working kiosk cannot be locked out by its own use.
 * Other devices, and the same device from another IP, are unaffected.
 *
 * <p>State lives in a size-bounded Caffeine cache whose entries expire on their own, so memory cannot
 * grow without limit. Callers must build keys with {@link #key}, which only embeds the device id of a
 * device that really exists; invented usernames/ids all collapse into one per-IP key.
 * Per instance (in memory), like the other limiters.
 */
@Component
public class DeviceAuthThrottle {

    private static final long LOCKOUT_MINUTES = RateLimitConfig.DEVICE_AUTH_LOCKOUT.toMinutes();

    private static final class State {
        int failures;
        long lockedUntilMillis;
    }

    private final Cache<String, State> cache = Caffeine.newBuilder()
            .expireAfterWrite(RateLimitConfig.DEVICE_AUTH_LOCKOUT)
            .maximumSize(10_000)
            .build();

    /** @param deviceId id of an existing device, or null when the caller named an unknown one */
    public static String key(Long deviceId, String clientIp) {
        String ip = clientIp == null ? "unknown" : clientIp;
        return (deviceId == null ? "unknown-device" : "device-" + deviceId) + "|" + ip;
    }

    /** @throws RateLimitExceededException (429 + Retry-After) while the key is locked */
    public void checkNotLocked(String key) {
        State s = cache.getIfPresent(key);
        if (s == null) {
            return;
        }
        long remainingMs;
        synchronized (s) {
            remainingMs = s.lockedUntilMillis - System.currentTimeMillis();
        }
        if (remainingMs > 0) {
            long retryAfter = Math.max(1, (remainingMs + 999) / 1000);
            throw new RateLimitExceededException(
                    "Too many incorrect attempts. This device is locked for " + LOCKOUT_MINUTES
                            + " minutes from this location. Try again in "
                            + ((retryAfter + 59) / 60)
                            + " minute(s).",
                    retryAfter);
        }
    }

    public void recordFailure(String key) {
        State s = cache.get(key, k -> new State());
        synchronized (s) {
            long now = System.currentTimeMillis();
            if (s.lockedUntilMillis > 0 && s.lockedUntilMillis <= now) {
                s.failures = 0;
                s.lockedUntilMillis = 0;
            }
            s.failures++;
            if (s.failures >= RateLimitConfig.DEVICE_AUTH_MAX_FAILURES) {
                s.lockedUntilMillis = now + RateLimitConfig.DEVICE_AUTH_LOCKOUT.toMillis();
            }
        }
        cache.put(key, s); // refresh the expiry window from the latest failure
    }

    public void recordSuccess(String key) {
        cache.invalidate(key);
    }
}
