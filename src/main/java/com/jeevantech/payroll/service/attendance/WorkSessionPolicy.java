package com.jeevantech.payroll.service.attendance;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Whether a given attendance date is measured by its work sessions (see {@link WorkSessions}), or
 * the old way, first arrival to last departure.
 *
 * <p>Measuring by sessions changes what a day is worth: the time between two stints stops counting
 * as work, so overtime and worked hours come down, and a half day no longer earns overtime. Old days
 * are recomputed routinely, so a plain switch would silently repay history. Like
 * {@link ShiftInferencePolicy}, this is therefore dated: days on or after {@code effective-from} are
 * measured by sessions, earlier days keep being measured as they were paid.
 *
 * <pre>
 *   app.attendance.work-sessions.enabled:        true / false
 *   app.attendance.work-sessions.effective-from: yyyy-MM-dd
 * </pre>
 *
 * <p>An unset or unparseable date disables it rather than applying it to all of history.
 */
@Slf4j
@Component
public class WorkSessionPolicy {

    private final boolean enabled;
    private final LocalDate effectiveFrom;

    public WorkSessionPolicy(
            @Value("${app.attendance.work-sessions.enabled:false}") boolean enabled,
            @Value("${app.attendance.work-sessions.effective-from:}") String effectiveFromRaw) {

        LocalDate parsed = null;
        if (effectiveFromRaw != null && !effectiveFromRaw.isBlank()) {
            try {
                parsed = LocalDate.parse(effectiveFromRaw.trim());
            } catch (DateTimeParseException ex) {
                log.error("app.attendance.work-sessions.effective-from is not a valid yyyy-MM-dd date "
                        + "('{}'). Work sessions are DISABLED — days are measured first-in to last-out.",
                        effectiveFromRaw);
            }
        }
        this.effectiveFrom = parsed;
        this.enabled = enabled && parsed != null;

        if (enabled && parsed == null) {
            log.error("Work sessions are enabled but have no effective-from date; they will not apply. "
                    + "Set app.attendance.work-sessions.effective-from.");
        } else if (this.enabled) {
            log.info("Work sessions ACTIVE from {} onward. Earlier dates keep first-in to last-out.",
                    this.effectiveFrom);
        } else {
            log.info("Work sessions are off; every day is measured first-in to last-out.");
        }
    }

    /** True when this date is measured by its work sessions. */
    public boolean appliesTo(LocalDate attendDate) {
        return enabled && attendDate != null && !attendDate.isBefore(effectiveFrom);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Null when work sessions are off. */
    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }
}
