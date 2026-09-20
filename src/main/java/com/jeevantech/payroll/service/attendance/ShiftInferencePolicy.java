package com.jeevantech.payroll.service.attendance;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Whether a given attendance date is measured by the shift its punches match, or by the roster.
 *
 * <h2>Why a date and not just a switch</h2>
 *
 * <p>A shift decides a day's expected minutes, and expected minutes decide the half-day line and
 * the overtime minutes. Changing which shift measures a day therefore changes what that day is
 * worth. A plain on/off flag would rewrite history the moment any old day was recomputed — and old
 * days are recomputed routinely, by a correction being approved, a punch being imported late, or
 * somebody pressing Re-aggregate on a past month.
 *
 * <p>So the change is dated. Days on or after {@code effective-from} are measured by the matched
 * shift; days before it keep being measured by the roster, so re-running a closed month reproduces
 * exactly what it was paid on. The monthly FINALIZED guard protects the monthly total, but not the
 * daily rows underneath it — this is what protects those.
 *
 * <h2>Configuration</h2>
 *
 * <pre>
 *   app.attendance.shift-inference.enabled:        true / false
 *   app.attendance.shift-inference.effective-from: yyyy-MM-dd
 * </pre>
 *
 * <p>An unset or unparseable date disables inference rather than applying it everywhere. That is
 * deliberate: the fail-safe direction for a payroll input is the behaviour that was already signed
 * off, not a new one switched on by a missing property.
 */
@Slf4j
@Component
public class ShiftInferencePolicy {

    private final boolean enabled;
    private final LocalDate effectiveFrom;

    public ShiftInferencePolicy(
            @Value("${app.attendance.shift-inference.enabled:false}") boolean enabled,
            @Value("${app.attendance.shift-inference.effective-from:}") String effectiveFromRaw) {

        LocalDate parsed = null;
        if (effectiveFromRaw != null && !effectiveFromRaw.isBlank()) {
            try {
                parsed = LocalDate.parse(effectiveFromRaw.trim());
            } catch (DateTimeParseException ex) {
                log.error("app.attendance.shift-inference.effective-from is not a valid yyyy-MM-dd date "
                        + "('{}'). Shift inference is DISABLED — days will be measured by the roster.",
                        effectiveFromRaw);
            }
        }
        this.effectiveFrom = parsed;
        this.enabled = enabled && parsed != null;

        if (enabled && parsed == null) {
            log.error("Shift inference is enabled but has no effective-from date; it will not apply. "
                    + "Set app.attendance.shift-inference.effective-from.");
        } else if (this.enabled) {
            log.info("Shift inference ACTIVE from {} onward. Earlier dates stay roster-measured.",
                    this.effectiveFrom);
        } else {
            log.info("Shift inference is off; every day is measured by the rostered shift.");
        }
    }

    /** True when this date's shift should come from its punches rather than the roster. */
    public boolean appliesTo(LocalDate attendDate) {
        return enabled && attendDate != null && !attendDate.isBefore(effectiveFrom);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Null when inference is off. */
    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }
}
