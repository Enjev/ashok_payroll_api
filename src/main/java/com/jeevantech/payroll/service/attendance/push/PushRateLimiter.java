package com.jeevantech.payroll.service.attendance.push;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * A per-address request ceiling for the machine endpoints, which are open to the internet.
 *
 * <p>Twenty machines behind one office address call about every ten seconds each, which is a few
 * hundred requests a minute; the ceiling sits well above that and well below anything that could
 * hurt the server. Counters live in memory and reset every minute.
 */
@Component
public class PushRateLimiter {

    private static final int MAX_TRACKED_ADDRESSES = 20_000;

    private final int perMinute;
    private final ConcurrentHashMap<String, int[]> counters = new ConcurrentHashMap<>();
    private volatile long windowStart = System.currentTimeMillis();

    public PushRateLimiter(@Value("${biometric.push.max-requests-per-minute:1500}") int perMinute) {
        this.perMinute = perMinute;
    }

    public boolean allow(String ip) {
        long now = System.currentTimeMillis();
        if (now - windowStart >= 60_000L) {
            synchronized (this) {
                if (now - windowStart >= 60_000L) {
                    counters.clear();
                    windowStart = now;
                }
            }
        }
        if (counters.size() > MAX_TRACKED_ADDRESSES) {
            return false; // under a flood from many addresses, refuse new ones rather than grow
        }
        int[] c = counters.computeIfAbsent(ip == null ? "?" : ip, k -> new int[1]);
        synchronized (c) {
            c[0]++;
            return c[0] <= perMinute;
        }
    }
}
