package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The candidate shifts for inference, read once and held briefly.
 *
 * <p>{@link ShiftInferenceService} needs the list of active shifts for every day it scores, and
 * the daily batch scores one day per employee per date — on staging that is 568 employees over an
 * 84-day range. Asking the database each time would add roughly fifty thousand identical queries
 * to a run whose cost is already dominated by round-trips.
 *
 * <p>Shift definitions change perhaps a few times a year, so a short time-to-live is ample. The
 * window is deliberately short rather than absent: an administrator who activates a shift and
 * reprocesses a day should see the new shift considered within the minute, without a restart.
 *
 * <p>Same pattern and same TTL as {@code PunchDirectionResolver}'s device-registry cache, which
 * exists for the same reason.
 */
@Component
@RequiredArgsConstructor
public class ActiveShiftProvider {

    private static final long CACHE_TTL_MILLIS = 60_000L;

    private final MasterShiftRepository shiftRepository;

    private volatile List<MasterShift> cached;
    private volatile long cachedAtMillis;

    /** Every active shift. Never null; empty when none are configured. */
    public List<MasterShift> activeShifts() {
        long now = System.currentTimeMillis();
        List<MasterShift> snapshot = cached;
        if (snapshot != null && (now - cachedAtMillis) < CACHE_TTL_MILLIS) {
            return snapshot;
        }
        List<MasterShift> fresh = shiftRepository.findByIsActiveTrue();
        if (fresh == null) fresh = List.of();
        cached = List.copyOf(fresh);
        cachedAtMillis = now;
        return cached;
    }

    /** Drops the cache, so the next read goes to the database. For tests and admin actions. */
    public void invalidate() {
        cached = null;
        cachedAtMillis = 0L;
    }
}
